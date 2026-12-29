package com.shopstream.inventory.messaging;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.shopstream.events.EventEnvelope;
import com.shopstream.events.OrderPlaced;
import com.shopstream.events.Topics;
import com.shopstream.inventory.stock.application.ReservationService;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/** Sends real messages through a real Kafka and checks what the listener does with them. */
@SpringBootTest(properties = {"spring.kafka.admin.auto-create=true", "spring.kafka.listener.auto-startup=true"})
@Testcontainers
class OrderEventsListenerTests {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:4.4.0");

    @Autowired
    KafkaTemplate<String, String> sender;

    @Autowired
    JsonMapper json;

    // the real handler, but Mockito counts the calls
    @MockitoSpyBean
    OrderPlacedHandler handler;

    // these tests are only about messages, so the stock work is switched off. ReservationTests checks that.
    @MockitoBean
    ReservationService reservations;

    @Test
    void anOrderPlacedEventReachesInventory() {
        UUID orderId = UUID.randomUUID();
        send(orderId, orderPlaced(orderId));
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> verify(handler, times(1)).handle(isOrder(orderId)));
    }

    @Test
    void aMessageThatKeepsFailingIsTriedFourTimesAndThenMovedToTheDeadLetterTopic() {
        UUID orderId = UUID.randomUUID();
        doThrow(new IllegalStateException("broken on purpose")).when(handler).handle(isOrder(orderId));

        send(orderId, orderPlaced(orderId));

        assertEquals(true, isInDeadLetters(orderId));
        verify(handler, times(4)).handle(isOrder(orderId)); // the first try and 3 retries
    }

    @Test
    void aMessageThatIsNotJsonGoesToTheDeadLetterTopic() {
        UUID key = UUID.randomUUID();
        send(key, "this is not JSON");
        assertEquals(true, isInDeadLetters(key));
    }

    // ---- YOUR TURN: delete the @Disabled lines when part 3 is done ----

    @Test
    void theSameEventTwiceIsHandledOnce() {
        UUID orderId = UUID.randomUUID();
        String message = orderPlaced(orderId);
        send(orderId, message);
        send(orderId, message);

        // same key, same partition: once this last order is handled, both copies were read too
        waitUntilEverythingBeforeIsRead(orderId);
        verify(handler, times(1)).handle(isOrder(orderId));
    }

    @Test
    void anEventThatFailedOnceIsNotMistakenForARepeat() {
        UUID orderId = UUID.randomUUID();
        doThrow(new IllegalStateException("fails the first time")).doCallRealMethod()
                .when(handler).handle(isOrder(orderId));

        send(orderId, orderPlaced(orderId));

        // the failed try must also undo its row in processed_events, or the retry would be skipped
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> verify(handler, times(2)).handle(isOrder(orderId)));
    }

    // ---- helpers ----

    private OrderPlaced isOrder(UUID orderId) {
        return argThat(order -> order != null && order.orderId().equals(orderId));
    }

    private void send(UUID key, String message) {
        sender.send(Topics.ORDER_EVENTS, key.toString(), message).join();
    }

    private void waitUntilEverythingBeforeIsRead(UUID key) {
        UUID lastOrder = UUID.randomUUID();
        send(key, orderPlaced(lastOrder));
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> verify(handler).handle(isOrder(lastOrder)));
    }

    private String orderPlaced(UUID orderId) {
        var order = new OrderPlaced(orderId, UUID.randomUUID(), 1L,
                List.of(new OrderPlaced.Line(UUID.randomUUID(), 2, 3000)), 6000,
                Instant.now().plusSeconds(120));
        return json.writeValueAsString(new EventEnvelope<>(UUID.randomUUID(), OrderPlaced.TYPE, 1,
                Instant.now(), "test", orderId, order));
    }

    /** Reads the dead-letter topic for up to 30 seconds, looking for a message with this key. */
    private boolean isInDeadLetters(UUID key) {
        Map<String, Object> settings = Map.of("bootstrap.servers", kafka.getBootstrapServers(),
                "group.id", UUID.randomUUID().toString(), "auto.offset.reset", "earliest");
        try (var consumer = new KafkaConsumer<>(settings, new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(Topics.ORDER_EVENTS_DLT));
            long end = System.nanoTime() + Duration.ofSeconds(30).toNanos();
            while (System.nanoTime() < end) {
                for (var message : consumer.poll(Duration.ofMillis(200))) {
                    if (key.toString().equals(message.key())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
