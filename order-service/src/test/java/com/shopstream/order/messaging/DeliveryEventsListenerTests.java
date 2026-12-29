package com.shopstream.order.messaging;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jayway.jsonpath.JsonPath;
import com.shopstream.events.DeliveryCompleted;
import com.shopstream.events.DeliveryPickedUp;
import com.shopstream.events.EventEnvelope;
import com.shopstream.events.OrderConfirmed;
import com.shopstream.events.OrderPacked;
import com.shopstream.events.PaymentCompleted;
import com.shopstream.events.RiderAssigned;
import com.shopstream.events.Topics;
import com.shopstream.order.ordering.application.NewOrder;
import com.shopstream.order.ordering.application.OrderService;
import com.shopstream.order.ordering.domain.Order;
import com.shopstream.order.ordering.domain.OrderStatus;
import com.shopstream.order.user.infrastructure.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/** The steps after CONFIRMED: the admin packs, and the Delivery service tells us what the rider does. */
@SpringBootTest(properties = {"spring.kafka.admin.auto-create=true", "spring.kafka.listener.auto-startup=true"})
@Testcontainers
class DeliveryEventsListenerTests {

    static final UUID RIDER = UUID.randomUUID();

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:4.4.0");

    @Autowired
    DeliveryEventsListener listener;

    @Autowired
    OrderService orders;

    @Autowired
    OutboxRepository outbox;

    @Autowired
    UserRepository users;

    @Autowired
    KafkaTemplate<String, String> sender;

    @Autowired
    PasswordEncoder hashes;

    @Autowired
    JsonMapper json;

    @Test
    void anOrderGoesFromConfirmedToDelivered() {
        Order order = confirmedOrder();
        orders.startPacking(order.getId());
        listener.onEvent(riderAssigned(order));
        assertEquals(OrderStatus.PACKING, read(order).getStatus()); // the rider is a field, not a status
        assertEquals("Ravi", read(order).getRiderName());

        orders.markPacked(order.getId());
        listener.onEvent(pickedUp(order));
        assertEquals(OrderStatus.OUT_FOR_DELIVERY, read(order).getStatus());

        sender.send(Topics.DELIVERY_EVENTS, order.getId().toString(), envelope(order, DeliveryCompleted.TYPE,
                new DeliveryCompleted(order.getId(), RIDER, Instant.now()))).join();
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                assertEquals(OrderStatus.DELIVERED, read(order).getStatus()));
    }

    @Test
    void deliveryHearsThatTheOrderIsConfirmedAndLaterPacked() {
        Order order = confirmedOrder();
        String confirmed = events(order, OrderConfirmed.TYPE).getFirst();
        assertEquals("MG Road, Pune", JsonPath.read(confirmed, "$.payload.dropAddress"));
        assertEquals(2, (int) JsonPath.read(confirmed, "$.payload.itemCount"));
        assertEquals("Admin", JsonPath.read(confirmed, "$.payload.customerName"));

        orders.startPacking(order.getId());
        assertEquals(0, events(order, OrderPacked.TYPE).size());
        orders.markPacked(order.getId());
        assertEquals(1, events(order, OrderPacked.TYPE).size());

        // a second tap on the same button
        assertThrows(ResponseStatusException.class, () -> orders.markPacked(order.getId()));
        assertEquals(1, events(order, OrderPacked.TYPE).size());
    }

    @Test
    void deliveryGetsOnlyAHashOfTheCodeAndItIsClearedAfterwards() {
        Order order = confirmedOrder();
        String otp = read(order).getDeliveryOtp();
        assertTrue(otp.matches("[0-9]{4}"));

        String confirmed = events(order, OrderConfirmed.TYPE).getFirst();
        String hash = JsonPath.read(confirmed, "$.payload.otpHash");
        assertNotEquals(otp, hash);
        assertTrue(hashes.matches(otp, hash));
        assertFalse(confirmed.contains("\"" + otp + "\""));

        orders.startPacking(order.getId());
        orders.markPacked(order.getId());
        listener.onEvent(pickedUp(order));
        assertEquals(otp, read(order).getDeliveryOtp());
        listener.onEvent(envelope(order, DeliveryCompleted.TYPE,
                new DeliveryCompleted(order.getId(), RIDER, Instant.now())));
        assertNull(read(order).getDeliveryOtp());
    }

    @Test
    void aPickupCannotSkipPacking() {
        Order order = confirmedOrder();
        listener.onEvent(pickedUp(order));
        assertEquals(OrderStatus.CONFIRMED, read(order).getStatus());
    }

    // ---- helpers ----

    private Order confirmedOrder() {
        // the admin that the service creates when it starts is good enough as a customer here
        UUID customer = users.findAll().getFirst().getId();
        var milk = new NewOrder.Line(UUID.randomUUID(), "Milk", 2, 3000);
        Order order = orders.place(customer, UUID.randomUUID().toString(),
                new NewOrder("MG Road, Pune", List.of(milk)));
        orders.paymentCompleted(new PaymentCompleted(order.getId(), UUID.randomUUID(), order.getTotal()));
        return order;
    }

    private Order read(Order order) {
        return orders.get(order.getId(), order.getCustomerId(), false);
    }

    private List<String> events(Order order, String type) {
        return outbox.findAll().stream()
                .filter(e -> e.getAggregateId().equals(order.getId()) && e.getEventType().equals(type))
                .map(OutboxEvent::getPayload)
                .toList();
    }

    private String riderAssigned(Order order) {
        return envelope(order, RiderAssigned.TYPE,
                new RiderAssigned(order.getId(), RIDER, "Ravi", "9000000001"));
    }

    private String pickedUp(Order order) {
        return envelope(order, DeliveryPickedUp.TYPE,
                new DeliveryPickedUp(order.getId(), RIDER, Instant.now()));
    }

    private String envelope(Order order, String type, Object payload) {
        return json.writeValueAsString(new EventEnvelope<>(UUID.randomUUID(), type, 1, Instant.now(),
                "test", order.getId(), payload));
    }
}
