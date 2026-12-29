package com.shopstream.order.ordering;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.shopstream.events.EventEnvelope;
import com.shopstream.events.OrderCancelled;
import com.shopstream.events.OrderConfirmed;
import com.shopstream.events.OrderPlaced;
import com.shopstream.events.PaymentCompleted;
import com.shopstream.events.PaymentFailed;
import com.shopstream.order.messaging.OutboxEvent;
import com.shopstream.order.messaging.OutboxRepository;
import com.shopstream.order.messaging.PaymentEventsListener;
import com.shopstream.order.ordering.application.NewOrder;
import com.shopstream.order.ordering.application.OrderService;
import com.shopstream.order.ordering.application.OrderTimeoutService;
import com.shopstream.order.ordering.domain.CancelReason;
import com.shopstream.order.ordering.domain.Order;
import com.shopstream.order.ordering.domain.OrderStatus;
import com.shopstream.order.user.infrastructure.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The 2-minute rule. A real PostgreSQL, but no Kafka. Nobody waits: the tests make an order older instead. */
@SpringBootTest
@Testcontainers
class OrderTimeoutTests {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    OrderTimeoutService timeouts;

    @Autowired
    PaymentEventsListener paymentListener;

    @Autowired
    OrderService orders;

    @Autowired
    OutboxRepository outbox;

    @Autowired
    UserRepository users;

    @Autowired
    JdbcClient db;

    @Autowired
    JsonMapper json;

    @Test
    void anOrderThatWaitedTooLongIsCancelledOnceAndTheOthersHearIt() {
        Order order = orderFrom(Duration.ofSeconds(121));

        timeouts.cancelLateOrders();
        timeouts.cancelLateOrders();

        assertEquals(OrderStatus.CANCELLED, read(order).getStatus());
        assertEquals(CancelReason.TIMEOUT, read(order).getCancelReason());
        List<JsonNode> cancels = events(order, OrderCancelled.TYPE);
        assertEquals(1, cancels.size());
        assertEquals(new OrderCancelled(order.getId(), OrderCancelled.TIMEOUT, "PLACED", order.getTotal()),
                json.treeToValue(cancels.getFirst(), OrderCancelled.class));
    }

    @Test
    void anOrderThatStillHasTimeIsLeftAlone() {
        Order order = orderFrom(Duration.ofSeconds(100));

        timeouts.cancelLateOrders();

        assertEquals(OrderStatus.PLACED, read(order).getStatus());
    }

    @Test
    void aPaidOrderIsNeverTooLate() {
        Order order = orderFrom(Duration.ofHours(1));
        paymentListener.onEvent(paid(order));

        timeouts.cancelLateOrders();

        assertEquals(OrderStatus.CONFIRMED, read(order).getStatus());
    }

    @Test
    void anAnswerAfterTheTimeLimitChangesNothing() {
        Order order = orderFrom(Duration.ofMinutes(3));
        timeouts.cancelLateOrders();

        paymentListener.onEvent(paid(order));
        paymentListener.onEvent(envelope(order, PaymentFailed.TYPE,
                new PaymentFailed(order.getId(), PaymentFailed.Reason.DECLINED)));

        assertEquals(CancelReason.TIMEOUT, read(order).getCancelReason());
        assertEquals(0, events(order, OrderConfirmed.TYPE).size());
        assertEquals(1, events(order, OrderCancelled.TYPE).size());
    }

    @Test
    void theOrderPlacedEventSaysUntilWhenItMayBePaid() {
        Order order = orderFrom(Duration.ZERO);

        OrderPlaced event = json.treeToValue(events(order, OrderPlaced.TYPE).getFirst(), OrderPlaced.class);

        assertEquals(order.getCreatedAt().plusSeconds(120), event.payBefore());
    }

    /** Both at the same moment, 30 times. Whoever wins, the order must never be confirmed and cancelled at once. */
    @Test
    void whenThePaymentAndTheTimeLimitMeetExactlyOneOfThemWins() throws Exception {
        try (var threads = Executors.newFixedThreadPool(2)) {
            for (int i = 0; i < 30; i++) {
                Order order = orderFrom(Duration.ofMinutes(3));
                String message = paid(order);
                var start = new CyclicBarrier(2);
                Future<?> payment = threads.submit(() -> {
                    start.await();
                    deliverLikeKafka(message);
                    return null;
                });
                Future<?> timeout = threads.submit(() -> {
                    start.await();
                    timeouts.cancelLateOrders();
                    return null;
                });
                payment.get();
                timeout.get();

                boolean confirmed = read(order).getStatus() == OrderStatus.CONFIRMED;
                assertTrue(confirmed || read(order).getStatus() == OrderStatus.CANCELLED);
                assertEquals(confirmed ? 1 : 0, events(order, OrderConfirmed.TYPE).size());
                assertEquals(confirmed ? 0 : 1, events(order, OrderCancelled.TYPE).size());
            }
        }
    }

    // ---- helpers ----

    /** Kafka brings a failed message again. */
    private void deliverLikeKafka(String message) {
        try {
            paymentListener.onEvent(message);
        } catch (OptimisticLockingFailureException e) {
            paymentListener.onEvent(message);
        }
    }

    /** Places an order, and then moves its created_at back. */
    private Order orderFrom(Duration ago) {
        UUID customer = users.findAll().getFirst().getId();
        var milk = new NewOrder.Line(UUID.randomUUID(), "Milk", 2, 3000);
        Order order = orders.place(customer, UUID.randomUUID().toString(),
                new NewOrder("MG Road, Pune", List.of(milk)));
        if (!ago.isZero()) {
            db.sql("UPDATE orders SET created_at = created_at - make_interval(secs => :secs) WHERE id = :id")
                    .param("secs", ago.toSeconds()).param("id", order.getId()).update();
        }
        return order;
    }

    private Order read(Order order) {
        return orders.get(order.getId(), order.getCustomerId(), false);
    }

    private String paid(Order order) {
        return envelope(order, PaymentCompleted.TYPE,
                new PaymentCompleted(order.getId(), UUID.randomUUID(), order.getTotal()));
    }

    private String envelope(Order order, String type, Object payload) {
        return json.writeValueAsString(new EventEnvelope<>(UUID.randomUUID(), type, 1, Instant.now(),
                "test", order.getId(), payload));
    }

    private List<JsonNode> events(Order order, String type) {
        return outbox.findAll().stream()
                .filter(e -> e.getAggregateId().equals(order.getId()) && e.getEventType().equals(type))
                .map(OutboxEvent::getPayload)
                .map(p -> json.<EventEnvelope<JsonNode>>readValue(p, new TypeReference<>() { }).payload())
                .toList();
    }
}
