package com.shopstream.delivery;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.shopstream.delivery.deliveries.application.DeliveryService;
import com.shopstream.delivery.deliveries.infrastructure.DeliveryRepository;
import com.shopstream.delivery.messaging.OrderEventsListener;
import com.shopstream.delivery.messaging.OutboxEvent;
import com.shopstream.delivery.messaging.OutboxRepository;
import com.shopstream.delivery.riders.application.RiderService;
import com.shopstream.delivery.riders.domain.RiderStatus;
import com.shopstream.events.EventEnvelope;
import com.shopstream.events.OrderConfirmed;
import com.shopstream.events.OrderPacked;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/** A real PostgreSQL, but no Kafka: the tests hand the events to the listener themselves. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class DeliveryTests {

    static final String OTP = "4821";
    static final AtomicLong nextNumber = new AtomicLong(9000000000L);

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    OrderEventsListener listener;

    @Autowired
    DeliveryService deliveries;

    @Autowired
    DeliveryRepository deliveryTable;

    @Autowired
    RiderService riders;

    @Autowired
    OutboxRepository outbox;

    @Autowired
    TransactionTemplate transaction;

    @Autowired
    PasswordEncoder hashes;

    @Autowired
    JsonMapper json;

    // ---- login and roles ----

    @Test
    void aRiderLogsInWithPhoneAndPin() throws Exception {
        String phone = nextPhone();
        send("/api/riders", admin(), """
                {"name":"Ravi","phone":"%s","pin":"1234"}""".formatted(phone))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OFFLINE"))
                .andExpect(jsonPath("$.pinHash").doesNotExist());

        String token = JsonPath.read(logIn(phone, "1234").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.token");
        mockMvc.perform(get("/api/rider/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Ravi"));
        logIn(phone, "9999").andExpect(status().isUnauthorized());
    }

    @Test
    void aDeactivatedRiderCannotLogInOrGoOnline() throws Exception {
        String phone = nextPhone();
        UUID rider = riders.create("Ravi", phone, "1234").getId();
        send("/api/riders/" + rider + "/deactivate", admin(), "").andExpect(status().isOk());

        logIn(phone, "1234").andExpect(status().isUnauthorized());
        // a token from before still works for up to 12 hours, but it is of no use
        send("/api/rider/online", rider(rider), "").andExpect(status().isForbidden());
    }

    @Test
    void everyRoleReachesOnlyItsOwnAddresses() throws Exception {
        UUID rider = onlineRider();
        mockMvc.perform(get("/api/riders")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/riders").with(rider(rider))).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/rider/me").with(admin())).andExpect(status().isForbidden());
        assign(UUID.randomUUID(), rider, rider(rider)).andExpect(status().isForbidden());
    }

    // ---- one delivery, from start to end ----

    @Test
    void anOrderIsAssignedPickedUpAndDelivered() throws Exception {
        UUID order = confirmedOrder();
        UUID rider = onlineRider();

        assign(order, rider, admin()).andExpect(status().isOk())
                .andExpect(jsonPath("$.riderName").value("Ravi"));
        tap(order, "picked-up", rider).andExpect(status().isConflict()); // not packed yet
        packed(order);

        tap(order, "picked-up", rider).andExpect(status().isOk())
                .andExpect(jsonPath("$.delivery.status").value("PICKED_UP"))
                .andExpect(jsonPath("$.delivery.customerPhone").value("9876543210"));
        deliver(order, rider, OTP).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AVAILABLE")) // free for the next order
                .andExpect(jsonPath("$.delivery").value(nullValue())); // and the customer is out of sight

        assertEquals(List.of("RiderAssigned", "DeliveryPickedUp", "DeliveryCompleted"), eventsAbout(order));
    }

    @Test
    void theSameEventTwiceMakesOneDelivery() {
        UUID order = UUID.randomUUID();
        String message = confirmed(order);
        listener.onEvent(message);
        listener.onEvent(message);
        listener.onEvent(confirmed(order)); // another event id, but the same order

        assertEquals(1, deliveryTable.findAll().stream().filter(d -> d.getOrderId().equals(order)).count());
    }

    @Test
    void anOldOrderWithoutADeliveryDoesNotBlockTheListener() {
        packed(UUID.randomUUID()); // must not throw
    }

    @Test
    void aRiderCannotTouchAnotherRidersDelivery() throws Exception {
        UUID order = confirmedOrder();
        assign(order, onlineRider(), admin()).andExpect(status().isOk());
        packed(order);
        tap(order, "picked-up", onlineRider()).andExpect(status().isForbidden());
    }

    @Test
    void anOrderCannotGetASecondRider() throws Exception {
        UUID order = confirmedOrder();
        assign(order, onlineRider(), admin()).andExpect(status().isOk());
        assign(order, onlineRider(), admin()).andExpect(status().isConflict());
    }

    // ---- the delivery code ----

    @Test
    void aWrongCodeDoesNotDeliverButTheRightOneDoes() throws Exception {
        UUID order = confirmedOrder();
        UUID rider = riderAtTheDoor(order);

        tap(order, "delivered", rider).andExpect(status().isBadRequest()); // no code at all
        deliver(order, rider, "12").andExpect(status().isBadRequest());
        deliver(order, rider, "0000").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Wrong code. Tries left: 4"));
        assertEquals(List.of("RiderAssigned", "DeliveryPickedUp"), eventsAbout(order));

        deliver(order, rider, OTP).andExpect(status().isOk());
        assertNull(deliveryTable.findByOrderId(order).orElseThrow().getOtpHash());
    }

    @Test
    void fiveWrongCodesLockTheHandoverUntilAnAdminUnlocksIt() throws Exception {
        UUID order = confirmedOrder();
        UUID rider = riderAtTheDoor(order);
        for (int i = 0; i < 5; i++) {
            deliver(order, rider, "0000").andExpect(status().isUnprocessableContent());
        }

        deliver(order, rider, OTP).andExpect(status().isConflict()); // even the right code is too late now
        mockMvc.perform(get("/api/rider/me").with(rider(rider)))
                .andExpect(jsonPath("$.delivery.otpLocked").value(true));
        mockMvc.perform(get("/api/riders").with(admin()))
                .andExpect(jsonPath("$[?(@.id == '" + rider + "')].lockedOrderId").value(order.toString()));

        send("/api/deliveries/" + order + "/unlock", rider(rider), "").andExpect(status().isForbidden());
        send("/api/deliveries/" + order + "/unlock", admin(), "").andExpect(status().isNoContent());
        send("/api/deliveries/" + order + "/unlock", admin(), "").andExpect(status().isConflict());
        deliver(order, rider, OTP).andExpect(status().isOk());
    }

    @Test
    void anOrderFromBeforeTheCodeExistedNeedsNone() throws Exception {
        UUID order = UUID.randomUUID();
        listener.onEvent(confirmed(order, null));
        UUID rider = riderAtTheDoor(order);
        tap(order, "delivered", rider).andExpect(status().isOk());
    }

    // ---- who may be assigned ----

    @Test
    void aRiderWhoIsOfflineOrBusyCannotBeAssigned() throws Exception {
        UUID offline = riders.create("Ravi", nextPhone(), "1234").getId();
        assign(confirmedOrder(), offline, admin()).andExpect(status().isConflict());

        UUID busy = onlineRider();
        assign(confirmedOrder(), busy, admin()).andExpect(status().isOk());
        assign(confirmedOrder(), busy, admin()).andExpect(status().isConflict());
        send("/api/rider/offline", rider(busy), "").andExpect(status().isConflict());
    }

    @Test
    void twoAdminsAtTheSameMomentCannotGiveOneRiderTwoOrders() {
        UUID rider = onlineRider();
        UUID firstOrder = confirmedOrder();
        UUID secondOrder = confirmedOrder();

        // The first admin's transaction has read the rider ("free!") but is not finished yet.
        // In that moment the second admin assigns the same rider, and finishes first.
        assertThrows(OptimisticLockingFailureException.class, () -> transaction.executeWithoutResult(t -> {
            deliveries.assign(firstOrder, rider);
            onAnotherThread(() -> deliveries.assign(secondOrder, rider));
        }));

        assertEquals(secondOrder, deliveries.current(rider).orElseThrow().getOrderId());
        assertEquals(List.of(), eventsAbout(firstOrder)); // nobody hears about the assignment that failed
        assertEquals(RiderStatus.ON_DELIVERY, riders.get(rider).getStatus());
    }

    // ---- helpers ----

    private void onAnotherThread(Runnable work) {
        CompletableFuture.runAsync(work).orTimeout(10, TimeUnit.SECONDS).join();
    }

    private UUID onlineRider() {
        UUID id = riders.create("Ravi", nextPhone(), "1234").getId();
        riders.setOnline(id, true);
        return id;
    }

    /** Assigned, packed and picked up: only the code is missing. */
    private UUID riderAtTheDoor(UUID order) throws Exception {
        UUID rider = onlineRider();
        assign(order, rider, admin()).andExpect(status().isOk());
        packed(order);
        tap(order, "picked-up", rider).andExpect(status().isOk());
        return rider;
    }

    private UUID confirmedOrder() {
        UUID order = UUID.randomUUID();
        listener.onEvent(confirmed(order));
        return order;
    }

    private String confirmed(UUID order) {
        return confirmed(order, hashes.encode(OTP));
    }

    private String confirmed(UUID order, String otpHash) {
        return envelope(order, OrderConfirmed.TYPE, new OrderConfirmed(order, nextNumber.incrementAndGet(), 1L,
                UUID.randomUUID(), "MG Road, Pune", "Asha", "9876543210", 2, 0, otpHash));
    }

    private void packed(UUID order) {
        listener.onEvent(envelope(order, OrderPacked.TYPE, new OrderPacked(order, 1L)));
    }

    private String envelope(UUID order, String type, Object payload) {
        return json.writeValueAsString(new EventEnvelope<>(UUID.randomUUID(), type, 1, Instant.now(),
                "test", order, payload));
    }

    private List<String> eventsAbout(UUID order) {
        return outbox.findTop100ByPublishedAtIsNullOrderBySeqAsc().stream()
                .filter(e -> e.getAggregateId().equals(order))
                .map(OutboxEvent::getEventType)
                .toList();
    }

    private ResultActions assign(UUID order, UUID rider,
                                 RequestPostProcessor who) throws Exception {
        return send("/api/deliveries/" + order + "/assign", who, "{\"riderId\":\"" + rider + "\"}");
    }

    private ResultActions tap(UUID order, String button, UUID rider) throws Exception {
        return send("/api/rider/deliveries/" + order + "/" + button, rider(rider), "");
    }

    private ResultActions deliver(UUID order, UUID rider, String otp) throws Exception {
        return send("/api/rider/deliveries/" + order + "/delivered", rider(rider), "{\"otp\":\"" + otp + "\"}");
    }

    private ResultActions logIn(String phone, String pin) throws Exception {
        return mockMvc.perform(post("/api/rider/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"phone\":\"" + phone + "\",\"pin\":\"" + pin + "\"}"));
    }

    private ResultActions send(String path, RequestPostProcessor who,
                               String body) throws Exception {
        return mockMvc.perform(post(path).with(who).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private RequestPostProcessor admin() {
        return jwt().jwt(t -> t.subject(UUID.randomUUID().toString()).claim("role", "ADMIN"))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    private RequestPostProcessor rider(UUID id) {
        return jwt().jwt(t -> t.subject(id.toString()).claim("role", "RIDER"))
                .authorities(new SimpleGrantedAuthority("ROLE_RIDER"));
    }

    private String nextPhone() {
        return String.valueOf(nextNumber.incrementAndGet());
    }
}
