package com.shopstream.order.messaging;

import com.shopstream.events.Topics;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Moves events from the outbox table to Kafka. OutboxJobs calls it every half second. */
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
        List<OutboxEvent> waiting = outbox.findTop100ByPublishedAtIsNullOrderBySeqAsc();

        // YOUR TURN, part 2: send each waiting event, oldest first.
        //   For each event:
        //   - Send it: kafka.send(topic, key, value). The topic is Topics.ORDER_EVENTS,
        //     the key is the order id as text, the value is event.getPayload().
        //   - Wait until Kafka says "I have it": add .get(15, TimeUnit.SECONDS) after send(...).
        //   - Only then call event.markPublished(clock.instant()).
        //     No save() needed: Hibernate sees the change and updates the row when this method ends.
        //   Put a try/catch around it. In the catch: log.warn(...) and return, to stop the loop.
        //   Why stop, and not carry on with the next event?
        //   Why mark it after the wait, and not before?

        for (OutboxEvent event : waiting) {
            try {
                // send to Kafka and wait for its answer
                kafka.send(Topics.ORDER_EVENTS,event.getAggregateId().toString() ,event.getPayload()).get(15, TimeUnit.SECONDS);
                event.markPublished(clock.instant());
                // then mark the event as published
            } catch (Exception e) {
                // log a warning, then return
                log.warn("Could not send event {}, trying again soon", event.getId(), e);
                return;
            }
        }

    }
}
