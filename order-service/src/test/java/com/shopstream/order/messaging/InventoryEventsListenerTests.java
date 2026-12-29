package com.shopstream.order.messaging;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.shopstream.events.EventEnvelope;
import com.shopstream.events.StockRejected;
import com.shopstream.events.StockReserved;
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

/** What the Order service does with Inventory's answers. */
@SpringBootTest(properties = {"spring.kafka.admin.auto-create=true", "spring.kafka.listener.auto-startup=true"})
@Testcontainers
class InventoryEventsListenerTests {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:4.4.0");

    @Autowired
    InventoryEventsListener listener;

    @Autowired
    OrderService orders;

    @Autowired
    UserRepository users;

    @Autowired
    KafkaTemplate<String, String> sender;

    @Autowired
    JsonMapper json;

    @Test
    void aRejectionThatArrivesThroughKafkaCancelsTheOrder() {
        Order order = newOrder();
        sender.send(Topics.INVENTORY_EVENTS, order.getId().toString(),
                rejected(order, StockRejected.Reason.OUT_OF_STOCK)).join();

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                assertEquals(OrderStatus.CANCELLED, read(order).getStatus()));
        assertEquals(CancelReason.OUT_OF_STOCK, read(order).getCancelReason());
    }

    @Test
    void aRejectionRemembersWhichProductWasTheProblem() {
        Order order = newOrder();
        UUID milk = order.getItems().getFirst().getProductId();

        listener.onEvent(envelope(order, StockRejected.TYPE,
                new StockRejected(order.getId(), StockRejected.Reason.OUT_OF_STOCK, milk, 2, 0, 3000L)));

        assertEquals(milk, read(order).getCancelledProductId());
    }

    @Test
    void theSameRejectionTwiceChangesNothingMore() {
        Order order = newOrder();
        String message = rejected(order, StockRejected.Reason.PRICE_CHANGED);

        listener.onEvent(message);
        listener.onEvent(message);
        // a different event about an order that is already cancelled must not change the reason
        listener.onEvent(rejected(order, StockRejected.Reason.OUT_OF_STOCK));

        assertEquals(CancelReason.PRICE_CHANGED, read(order).getCancelReason());
    }

    @Test
    void aReservedOrderWaitsForPayment() {
        Order order = newOrder();
        listener.onEvent(envelope(order, StockReserved.TYPE,
                new StockReserved(order.getId(), UUID.randomUUID(), order.getTotal(), Instant.now().plusSeconds(120))));

        assertEquals(OrderStatus.PLACED, read(order).getStatus());
        assertNull(read(order).getCancelReason());
    }

    // ---- helpers ----

    private Order newOrder() {
        UUID customer = users.findAll().getFirst().getId();
        var milk = new NewOrder.Line(UUID.randomUUID(), "Milk", 2, 3000);
        return orders.place(customer, UUID.randomUUID().toString(), new NewOrder("MG Road, Pune", List.of(milk)));
    }

    private Order read(Order order) {
        return orders.get(order.getId(), order.getCustomerId(), false);
    }

    private String rejected(Order order, StockRejected.Reason reason) {
        return envelope(order, StockRejected.TYPE,
                new StockRejected(order.getId(), reason, UUID.randomUUID(), 2, 0, 3000L));
    }

    private String envelope(Order order, String type, Object payload) {
        return json.writeValueAsString(new EventEnvelope<>(UUID.randomUUID(), type, 1, Instant.now(),
                "test", order.getId(), payload));
    }
}
