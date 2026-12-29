package com.shopstream.delivery;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shopstream.delivery.deliveries.application.DeliveryService;
import com.shopstream.delivery.offers.application.OfferService;
import com.shopstream.delivery.offers.application.OfferService.OpenOffer;
import com.shopstream.delivery.offers.application.OfferService.WaitingOrder;
import com.shopstream.delivery.riders.application.RiderService;
import com.shopstream.delivery.riders.domain.RiderStatus;
import com.shopstream.events.OrderConfirmed;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The queue of riders and the 15 seconds to answer. The timer is off: the tests call the OfferService themselves. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class RiderQueueTests {

    static final AtomicLong nextNumber = new AtomicLong(9000000000L);

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    OfferService offers;

    @Autowired
    DeliveryService deliveries;

    @Autowired
    RiderService riders;

    @Autowired
    TransactionTemplate transaction;

    @Autowired
    JdbcClient db;

    @Autowired
    MockMvc mockMvc;

    /** Every test starts with empty queues. */
    @BeforeEach
    void empty() {
        db.sql("TRUNCATE offers, deliveries, riders, outbox").update();
    }

    // ---- who is asked ----

    @Test
    void theRiderWhoIsFreeTheLongestIsAskedFirst() {
        UUID ravi = onlineRider("Ravi");
        UUID meena = onlineRider("Meena");
        riders.setOnline(ravi, true); // a second tap on "Go online" does not cost him his place
        UUID order = confirmedOrder();

        offers.offerWaiting();
        assertTrue(isAsked(ravi));
        assertFalse(isAsked(meena));

        accept(ravi);
        assertEquals(order, deliveries.current(ravi).orElseThrow().getOrderId());
        assertEquals(RiderStatus.ON_DELIVERY, riders.get(ravi).getStatus());
        assertEquals(List.of(), offers.waitingOrders());
    }

    @Test
    void theOldestOrderGetsTheFirstFreeRider() {
        UUID first = confirmedOrder();
        UUID second = confirmedOrder();
        offers.offerWaiting(); // no riders yet, so both orders wait
        UUID ravi = onlineRider("Ravi");

        offers.offerWaiting();
        assertEquals(List.of(new WaitingOrder(first, "Ravi", false), new WaitingOrder(second, null, false)),
                offers.waitingOrders());

        accept(ravi);
        UUID meena = onlineRider("Meena");
        offers.offerWaiting();
        accept(meena);
        assertEquals(second, deliveries.current(meena).orElseThrow().getOrderId());
    }

    @Test
    void afterANoTheNextRiderIsAskedAndTheFirstOneGoesToTheBack() {
        UUID ravi = onlineRider("Ravi");
        UUID meena = onlineRider("Meena");
        confirmedOrder();

        offers.offerWaiting();
        offers.reject(offer(ravi).id(), ravi);
        offers.offerWaiting();
        assertFalse(isAsked(ravi));
        assertTrue(isAsked(meena));
        assertTrue(riders.get(ravi).getFreeSince().isAfter(riders.get(meena).getFreeSince()));
    }

    @Test
    void whoeverDoesNotAnswerInTimeLosesTheOffer() {
        UUID ravi = onlineRider("Ravi");
        UUID meena = onlineRider("Meena");
        confirmedOrder();
        offers.offerWaiting();
        UUID offer = offer(ravi).id();

        offers.closeExpired(); // the 15 seconds are not over
        assertTrue(isAsked(ravi));

        timeIsUp();
        assertFalse(isAsked(ravi));
        assertThrows(ResponseStatusException.class, () -> offers.accept(offer, ravi)); // even before the timer ran
        offers.closeExpired();
        offers.offerWaiting();
        assertTrue(isAsked(meena));
    }

    @Test
    void aRiderWhoGoesOfflineDoesNotHoldUpTheOrder() {
        UUID ravi = onlineRider("Ravi");
        UUID meena = onlineRider("Meena");
        confirmedOrder();
        offers.offerWaiting();

        riders.setOnline(ravi, false);
        offers.offerWaiting();
        assertTrue(isAsked(meena));
    }

    @Test
    void whenNobodyAcceptsTheAdminCanChooseAndRidersAreAskedAgainAfterAMinute() {
        UUID ravi = onlineRider("Ravi");
        UUID order = confirmedOrder();
        offers.offerWaiting();
        assertThrows(ResponseStatusException.class, () -> deliveries.assign(order, ravi)); // Ravi decides now

        offers.reject(offer(ravi).id(), ravi);
        offers.offerWaiting();
        assertFalse(isAsked(ravi)); // not again at once
        assertEquals(List.of(new WaitingOrder(order, null, true)), offers.waitingOrders());

        db.sql("UPDATE offers SET offered_at = offered_at - interval '61 seconds'").update();
        offers.offerWaiting();
        assertTrue(isAsked(ravi));

        offers.reject(offer(ravi).id(), ravi);
        deliveries.assign(order, ravi);
        assertEquals(List.of(), offers.waitingOrders());
    }

    @Test
    void anOrderThatNobodyWantsDoesNotBlockTheNextOne() {
        UUID ravi = onlineRider("Ravi");
        confirmedOrder();
        offers.offerWaiting();
        offers.reject(offer(ravi).id(), ravi);

        UUID next = confirmedOrder();
        offers.offerWaiting();
        accept(ravi);
        assertEquals(next, deliveries.current(ravi).orElseThrow().getOrderId());
    }

    // ---- two things at the same moment ----

    @Test
    void acceptWinsWhenTheTimerComesWhileItIsBeingSaved() throws Exception {
        UUID ravi = onlineRider("Ravi");
        UUID order = confirmedOrder();
        offers.offerWaiting();
        UUID offer = offer(ravi).id();
        db.sql("UPDATE offers SET expires_at = now() + interval '1 second'").update();

        CompletableFuture<?>[] timer = new CompletableFuture<?>[1];
        transaction.executeWithoutResult(t -> {
            offers.accept(offer, ravi); // in time, but not saved yet
            sleep(1200); // now the 15 seconds are over
            timer[0] = CompletableFuture.runAsync(offers::closeExpired);
            sleep(500); // the timer sees an open offer, and has to wait for us
            assertFalse(timer[0].isDone());
        });
        timer[0].get(10, TimeUnit.SECONDS);

        assertEquals(order, deliveries.current(ravi).orElseThrow().getOrderId());
        assertEquals(List.of("ACCEPTED"), offerStatuses());
    }

    @Test
    void theTimerWinsWhenAcceptComesTooLate() {
        UUID ravi = onlineRider("Ravi");
        confirmedOrder();
        offers.offerWaiting();
        UUID offer = offer(ravi).id();
        timeIsUp();

        assertThrows(ResponseStatusException.class, () -> transaction.executeWithoutResult(t -> {
            offers.closeExpired();
            offers.accept(offer, ravi);
        }));
        offers.closeExpired();
        assertEquals(List.of("EXPIRED"), offerStatuses());
        assertTrue(deliveries.current(ravi).isEmpty());
    }

    @Test
    void tenTimersAtOnceGiveEveryOrderOneRider() {
        for (int i = 0; i < 5; i++) {
            onlineRider("Rider " + i);
            confirmedOrder();
        }
        CompletableFuture.allOf(IntStream.range(0, 10)
                .mapToObj(i -> CompletableFuture.runAsync(offers::offerWaiting))
                .toArray(CompletableFuture[]::new)).orTimeout(20, TimeUnit.SECONDS).join();

        assertEquals(5L, count("SELECT count(DISTINCT order_id) FROM offers"));
        assertEquals(5L, count("SELECT count(DISTINCT rider_id) FROM offers"));
        assertEquals(5L, count("SELECT count(*) FROM offers"));
    }

    // ---- the pages ----

    @Test
    void aRiderSeesAndAnswersOnlyTheirOwnOffer() throws Exception {
        UUID ravi = onlineRider("Ravi");
        UUID meena = onlineRider("Meena");
        UUID order = confirmedOrder();
        offers.offerWaiting();
        String accept = "/api/rider/offers/" + offer(ravi).id() + "/accept";

        mockMvc.perform(get("/api/rider/me").with(user(meena, "RIDER"))).andExpect(jsonPath("$.offer").value(nullValue()));
        mockMvc.perform(get("/api/rider/me").with(user(ravi, "RIDER")))
                .andExpect(jsonPath("$.offer.itemCount").value(2))
                .andExpect(jsonPath("$.offer.customerPhone").doesNotExist());
        mockMvc.perform(get("/api/deliveries/waiting").with(user(ravi, "RIDER"))).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/deliveries/waiting").with(user(UUID.randomUUID(), "ADMIN")))
                .andExpect(jsonPath("$[0].orderId").value(order.toString()))
                .andExpect(jsonPath("$[0].askedRider").value("Ravi"));

        mockMvc.perform(post(accept).with(user(meena, "RIDER"))).andExpect(status().isConflict());
        mockMvc.perform(post(accept).with(user(ravi, "RIDER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.delivery.customerPhone").value("9876543210"))
                .andExpect(jsonPath("$.offer").value(nullValue()));
        mockMvc.perform(post(accept).with(user(ravi, "RIDER"))).andExpect(status().isConflict()); // a second tap
        assertEquals(1L, count("SELECT count(*) FROM outbox WHERE event_type = 'RiderAssigned'"));
    }

    // ---- helpers ----

    private UUID onlineRider(String name) {
        UUID id = riders.create(name, String.valueOf(nextNumber.incrementAndGet()), "1234").getId();
        riders.setOnline(id, true);
        return id;
    }

    private UUID confirmedOrder() {
        UUID order = UUID.randomUUID();
        deliveries.orderConfirmed(new OrderConfirmed(order, nextNumber.incrementAndGet(), 1L, UUID.randomUUID(),
                "MG Road, Pune", "Asha", "9876543210", 2, 0, null));
        return order;
    }

    private OpenOffer offer(UUID rider) {
        return offers.openOfferOf(rider).orElseThrow();
    }

    private boolean isAsked(UUID rider) {
        return offers.openOfferOf(rider).isPresent();
    }

    private void accept(UUID rider) {
        offers.accept(offer(rider).id(), rider);
    }

    /** Instead of waiting 15 seconds, we move the end of the offer into the past. */
    private void timeIsUp() {
        db.sql("UPDATE offers SET expires_at = now() - interval '1 second' WHERE status = 'OFFERED'").update();
    }

    private List<String> offerStatuses() {
        return db.sql("SELECT status FROM offers").query(String.class).list();
    }

    private long count(String sql) {
        return db.sql(sql).query(Long.class).single();
    }

    private void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private RequestPostProcessor user(UUID id, String role) {
        return jwt().jwt(t -> t.subject(id.toString()).claim("role", role))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
}
