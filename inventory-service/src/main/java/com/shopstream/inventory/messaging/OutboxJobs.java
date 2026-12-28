package com.shopstream.inventory.messaging;

import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The timers for the outbox. Tests switch them off and call the relay themselves. */
@Component
@ConditionalOnProperty(name = "shopstream.outbox.jobs", havingValue = "true", matchIfMissing = true)
public class OutboxJobs {

    private static final Logger log = LoggerFactory.getLogger(OutboxJobs.class);

    private final OutboxRelay relay;
    private final OutboxRepository outbox;
    private final Clock clock;

    public OutboxJobs(OutboxRelay relay, OutboxRepository outbox, Clock clock) {
        this.relay = relay;
        this.outbox = outbox;
        this.clock = clock;
    }

    // fixedDelay: wait half a second after the last run ends, so two runs never overlap
    @Scheduled(fixedDelay = 500)
    public void send() {
        relay.sendWaiting();
    }

    @Scheduled(fixedDelay = 60_000)
    public void warnWhenStuck() {
        long stuck = outbox.countByPublishedAtIsNullAndCreatedAtBefore(clock.instant().minus(Duration.ofMinutes(1)));
        if (stuck > 0) {
            log.error("ALERT: {} events have waited more than 1 minute in the outbox. Is Kafka running?", stuck);
        }
    }

    // every night at 3
    @Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public void deleteOldSentEvents() {
        int deleted = outbox.deleteSentBefore(clock.instant().minus(Duration.ofDays(7)));
        log.info("Deleted {} old events from the outbox", deleted);
    }
}
