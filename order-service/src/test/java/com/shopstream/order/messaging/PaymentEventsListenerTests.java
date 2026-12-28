package com.shopstream.order.messaging;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.shopstream.events.EventEnvelope;
import com.shopstream.events.OrderCancelled;
import com.shopstream.events.PaymentCompleted;
import com.shopstream.events.PaymentFailed;
import com.shopstream.events.Topics;
import com.shopstream.order.ordering.application.NewOrder;
import com.shopstream.order.ordering.application.OrderService;
import com.shopstream.order.ordering.domain.CancelReason;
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
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/** What the Order service does with Payment's answers. */
@SpringBootTest(properties = {"spring.kafka.admin.auto-create=true", "spring.kafka.listener.auto-startup=true"})
@Testcontainers
class PaymentEventsListenerTests {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:4.4.0");

    @Autowired
    PaymentEventsListener listener;

    @Autowired
    OrderService orders;

    @Autowired
    OutboxRepository outbox;

    @Autowired
    UserRepository users;

    @Autowired
    KafkaTemplate<String, String> sender;

    @Autowired
    JsonMapper json;

    @Test
    void aPaymentThatArrivesThroughKafkaConfirmsTheOrder() {
        Order order = newOrder();
        sender.send(Topics.PAYMENT_EVENTS, order.getId().toString(), completed(order)).join();

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                assertEquals(OrderStatus.CONFIRMED, read(order).getStatus()));
        assertNull(read(order).getCancelReason());
    }

    @Test
    void aFailedPaymentCancelsTheOrderAndTellsInventoryOnce() {
        Order order = newOrder();
        String message = failed(order);

        listener.onEvent(message);
        listener.onEvent(message);

        assertEquals(OrderStatus.CANCELLED, read(order).getStatus());
        assertEquals(CancelReason.PAYMENT_FAILED, read(order).getCancelReason());
        assertEquals(1, cancelEvents(order));
    }

    @Test
    void aFailedPaymentCannotCancelAConfirmedOrder() {
        Order order = newOrder();
        listener.onEvent(completed(order));
        listener.onEvent(failed(order));

        assertEquals(OrderStatus.CONFIRMED, read(order).getStatus());
        assertEquals(0, cancelEvents(order));
    }

    // ---- helpers ----

    private long cancelEvents(Order order) {
        return outbox.findAll().stream()
                .filter(e -> e.getAggregateId().equals(order.getId()))
                .filter(e -> e.getEventType().equals(OrderCancelled.TYPE))
                .count();
    }

    private Order newOrder() {
        UUID customer = users.findAll().getFirst().getId();
        var milk = new NewOrder.Line(UUID.randomUUID(), "Milk", 2, 3000);
        return orders.place(customer, UUID.randomUUID().toString(), new NewOrder("MG Road, Pune", List.of(milk)));
    }

    private Order read(Order order) {
        return orders.get(order.getId(), order.getCustomerId(), false);
    }

    private String completed(Order order) {
        return envelope(order, PaymentCompleted.TYPE,
                new PaymentCompleted(order.getId(), UUID.randomUUID(), order.getTotal()));
    }

    private String failed(Order order) {
        return envelope(order, PaymentFailed.TYPE,
                new PaymentFailed(order.getId(), PaymentFailed.Reason.DECLINED));
    }

    private String envelope(Order order, String type, Object payload) {
        return json.writeValueAsString(new EventEnvelope<>(UUID.randomUUID(), type, 1, Instant.now(),
                "test", order.getId(), payload));
    }
}
