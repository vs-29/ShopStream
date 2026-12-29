package com.shopstream.delivery;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.shopstream.delivery.deliveries.infrastructure.DeliveryRepository;
import com.shopstream.delivery.offers.application.OfferService;
import com.shopstream.delivery.riders.application.RiderService;
import com.shopstream.events.EventEnvelope;
import com.shopstream.events.OrderConfirmed;
import com.shopstream.events.RiderAssigned;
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

/**
 * The whole service with everything switched on: OrderConfirmed goes in, a rider is asked and accepts,
 * and RiderAssigned comes out.
 */
@SpringBootTest(properties = {"spring.kafka.admin.auto-create=true", "spring.kafka.listener.auto-startup=true",
        "shopstream.outbox.jobs=true", "shopstream.offers.jobs=true"})
@Testcontainers
@DirtiesContext // stops the timers after this test, before its database goes away
class DeliveryKafkaTests {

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

    @Autowired
    RiderService riders;

    @Autowired
    OfferService offers;

    @Autowired
    DeliveryRepository table;

    @Test
    void aConfirmedOrderFindsARiderByItselfAndOrderHearsAboutIt() {
        UUID orderId = UUID.randomUUID();
        sender.send(Topics.ORDER_EVENTS, orderId.toString(), json.writeValueAsString(
                new EventEnvelope<>(UUID.randomUUID(), OrderConfirmed.TYPE, 1, Instant.now(), "test", orderId,
                        new OrderConfirmed(orderId, 1001L, 1L, UUID.randomUUID(), "MG Road, Pune", "Asha",
                                "9876543210", 2, 0, null)))).join();
        await().atMost(Duration.ofSeconds(30)).until(() -> table.existsByOrderId(orderId));

        UUID rider = riders.create("Ravi", "9000000001", "1234").getId();
        riders.setOnline(rider, true);
        await().atMost(Duration.ofSeconds(10)).until(() -> offers.openOfferOf(rider).isPresent());
        offers.accept(offers.openOfferOf(rider).orElseThrow().id(), rider);

        assertTrue(riderAssignedArrives(orderId));
    }

    private boolean riderAssignedArrives(UUID orderId) {
        Map<String, Object> settings = Map.of("bootstrap.servers", kafka.getBootstrapServers(),
                "group.id", UUID.randomUUID().toString(), "auto.offset.reset", "earliest");
        try (var consumer = new KafkaConsumer<>(settings, new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(Topics.DELIVERY_EVENTS));
            long end = System.nanoTime() + Duration.ofSeconds(30).toNanos();
            while (System.nanoTime() < end) {
                for (var message : consumer.poll(Duration.ofMillis(200))) {
                    if (orderId.toString().equals(message.key())
                            && message.value().contains(RiderAssigned.TYPE)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
