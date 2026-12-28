package com.shopstream.order.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.shopstream.events.OrderPlaced;
import com.shopstream.events.Topics;
import com.shopstream.order.ordering.application.NewOrder;
import com.shopstream.order.ordering.application.OrderService;
import com.shopstream.order.ordering.domain.Order;
import com.shopstream.order.user.domain.User;
import com.shopstream.order.user.infrastructure.UserRepository;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Runs a real PostgreSQL and a real Kafka. The timers are off, so each test decides when the relay runs. */
@SpringBootTest(properties = "spring.kafka.admin.auto-create=true")
@Testcontainers
class OutboxTests {

    static final UUID MILK = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:4.4.0");

    @Autowired
    OrderService orderService;

    @Autowired
    OutboxWriter writer;

    @Autowired
    OutboxRelay relay;

    @Autowired
    OutboxRepository outbox;

    @Autowired
    UserRepository users;

    @Autowired
    TransactionTemplate transaction;

    @BeforeEach
    void emptyTheOutbox() {
        outbox.deleteAllInBatch();
    }

    @Test
    void anEventCannotBeSavedWithoutATransaction() {
        assertThrows(IllegalTransactionStateException.class,
                () -> writer.add("Test", UUID.randomUUID(), Map.of()));
    }

    @Test
    void ifTheTransactionFailsTheEventIsGoneToo() {
        assertThrows(IllegalStateException.class, () -> transaction.executeWithoutResult(t -> {
            writer.add("Test", UUID.randomUUID(), Map.of());
            throw new IllegalStateException("something broke after saving the event");
        }));
        assertEquals(0, outbox.count());
    }

    // ---- YOUR TURN: delete each @Disabled line when that part is done ----

    @Test
    void placingAnOrderSavesOneEventEvenIfTheTapIsRepeated() {
        UUID customer = newCustomer();
        Order order = orderService.place(customer, "key-1", milk());
        orderService.place(customer, "key-1", milk());

        List<OutboxEvent> events = outbox.findAll();
        assertEquals(1, events.size());
        assertEquals(OrderPlaced.TYPE, events.getFirst().getEventType());
        assertEquals(order.getId(), events.getFirst().getAggregateId());
        assertNull(events.getFirst().getPublishedAt());
    }

    @Test
    void theRelaySendsWaitingEventsInOrderAndOnlyOnce() {
        UUID orderId = UUID.randomUUID();
        save("First", orderId);
        save("Second", orderId);

        relay.sendWaiting();
        relay.sendWaiting(); // nothing is waiting any more, so this must send nothing

        List<ConsumerRecord<String, String>> messages = messagesFor(orderId);
        assertEquals(2, messages.size());
        assertEquals(true, messages.get(0).value().contains("First"));
        assertEquals(true, messages.get(1).value().contains("Second"));
        outbox.findAll().forEach(e -> assertNotNull(e.getPublishedAt()));
    }

    // ---- helpers ----

    private void save(String type, UUID orderId) {
        transaction.executeWithoutResult(t -> writer.add(type, orderId, Map.of()));
    }

    private UUID newCustomer() {
        // the admin that the service creates when it starts is good enough as a customer here
        return users.findAll().stream().map(User::getId).findFirst().orElseThrow();
    }

    private NewOrder milk() {
        return new NewOrder("MG Road, Pune", List.of(new NewOrder.Line(MILK, "Milk", 2, 3000)));
    }

    /** Reads the topic from the start for 5 seconds and keeps the messages about this order. */
    private List<ConsumerRecord<String, String>> messagesFor(UUID orderId) {
        Map<String, Object> settings = Map.of("bootstrap.servers", kafka.getBootstrapServers(),
                "group.id", UUID.randomUUID().toString(), "auto.offset.reset", "earliest");
        List<ConsumerRecord<String, String>> found = new ArrayList<>();
        try (var consumer = new KafkaConsumer<>(settings, new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(Topics.ORDER_EVENTS));
            long end = System.nanoTime() + Duration.ofSeconds(5).toNanos();
            while (System.nanoTime() < end) {
                for (var message : consumer.poll(Duration.ofMillis(200))) {
                    if (orderId.toString().equals(message.key())) {
                        found.add(message);
                    }
                }
            }
        }
        return found;
    }
}
