package com.shopstream.inventory.messaging;

import com.shopstream.events.Topics;
import java.time.Clock;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Moves events from the outbox table to Kafka, like the one in the Order service. */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxRepository outbox;
    private final KafkaTemplate<String, String> kafka;
    private final Clock clock;

    public OutboxRelay(OutboxRepository outbox, KafkaTemplate<String, String> kafka, Clock clock) {
        this.outbox = outbox;
        this.kafka = kafka;
        this.clock = clock;
    }

    @Transactional
    public void sendWaiting() {
        if (!outbox.tryRelayLock()) {
            return; // another copy of this service is sending
        }
        for (OutboxEvent event : outbox.findTop100ByPublishedAtIsNullOrderBySeqAsc()) {
            try {
                kafka.send(Topics.INVENTORY_EVENTS, event.getAggregateId().toString(), event.getPayload())
                        .get(15, TimeUnit.SECONDS);
                event.markPublished(clock.instant());
            } catch (Exception e) {
                log.warn("Could not send event {}, trying again soon", event.getId(), e);
                return;
            }
        }
    }
}
