package com.shopstream.inventory.messaging;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface OutboxRepository extends JpaRepository<OutboxEvent, UUID> {

    /** The oldest 100 events that Kafka does not have yet. */
    List<OutboxEvent> findTop100ByPublishedAtIsNullOrderBySeqAsc();

    long countByPublishedAtIsNullAndCreatedAtBefore(Instant time);

    /**
     * Asks PostgreSQL for a lock that only one relay can hold. True: we have it until our transaction ends.
     * False: another copy of this service is already sending.
     */
    @Query(value = "select pg_try_advisory_xact_lock(727002)", nativeQuery = true)
    boolean tryRelayLock();

    @Modifying
    @Query("delete from OutboxEvent e where e.publishedAt < :time")
    int deleteSentBefore(Instant time);
}
