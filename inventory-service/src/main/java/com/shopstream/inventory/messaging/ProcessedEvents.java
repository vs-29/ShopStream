package com.shopstream.inventory.messaging;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** The list of events this service has already handled. */
@Component
public class ProcessedEvents {

    private final JdbcClient db;

    public ProcessedEvents(JdbcClient db) {
        this.db = db;
    }

    /**
     * Writes the event in the list. True: it is new. False: it was already there, so this is a repeat.
     * ON CONFLICT DO NOTHING means a repeat adds 0 rows instead of throwing an error.
     */
    public boolean addIfNew(UUID eventId, String consumerGroup) {
        int rowsAdded = db.sql("""
                        INSERT INTO processed_events (event_id, consumer_group, processed_at)
                        VALUES (:eventId, :consumerGroup, now())
                        ON CONFLICT DO NOTHING
                        """)
                .param("eventId", eventId)
                .param("consumerGroup", consumerGroup)
                .update();
        return rowsAdded == 1;
    }

    // Every night at 3. Kafka keeps events for 7 days, so after 14 days a repeat can no longer arrive.
    @Scheduled(cron = "0 0 3 * * *")
    public void deleteOld() {
        db.sql("DELETE FROM processed_events WHERE processed_at < now() - interval '14 days'").update();
    }
}
