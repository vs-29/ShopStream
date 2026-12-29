package com.shopstream.payment;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.shopstream.events.EventEnvelope;
import com.shopstream.events.PaymentCompleted;
import com.shopstream.events.StockReserved;
import com.shopstream.events.Topics;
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
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/** The whole service with everything switched on: StockReserved goes in, PaymentCompleted comes out. */
@SpringBootTest(properties = {"spring.kafka.admin.auto-create=true", "spring.kafka.listener.auto-startup=true",
        "shopstream.outbox.jobs=true", "shopstream.payments.jobs=true"})
@Testcontainers
@DirtiesContext // stops the timers after this test, before its database goes away
class PaymentKafkaTests {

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

    @Test
    void reservedStockLeadsToACompletedPayment() {
        UUID orderId = UUID.randomUUID();
        sender.send(Topics.INVENTORY_EVENTS, orderId.toString(), json.writeValueAsString(
                new EventEnvelope<>(UUID.randomUUID(), StockReserved.TYPE, 1, Instant.now(), "test", orderId,
                        new StockReserved(orderId, UUID.randomUUID(), 6000, Instant.now().plusSeconds(120))))).join();

        assertTrue(paymentCompletedArrives(orderId));
    }

    private boolean paymentCompletedArrives(UUID orderId) {
        Map<String, Object> settings = Map.of("bootstrap.servers", kafka.getBootstrapServers(),
                "group.id", UUID.randomUUID().toString(), "auto.offset.reset", "earliest");
        try (var consumer = new KafkaConsumer<>(settings, new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(Topics.PAYMENT_EVENTS));
            long end = System.nanoTime() + Duration.ofSeconds(30).toNanos();
            while (System.nanoTime() < end) {
                for (var message : consumer.poll(Duration.ofMillis(200))) {
                    if (orderId.toString().equals(message.key())
                            && message.value().contains(PaymentCompleted.TYPE)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
