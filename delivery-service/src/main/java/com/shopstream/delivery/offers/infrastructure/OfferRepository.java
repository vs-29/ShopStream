package com.shopstream.delivery.offers.infrastructure;

import com.shopstream.delivery.offers.domain.Offer;
import com.shopstream.delivery.offers.domain.OfferStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface OfferRepository extends JpaRepository<Offer, UUID> {

    // ---- Only one can win ----
    // A rider can press Accept in the same moment as the timer closes the offer. So every change says
    // "only if it is still OFFERED". PostgreSQL lets the second one wait for the first, and then it changes 0 rows.

    /** 1: the rider has the order. 0: too late, or not their offer. */
    @Modifying
    @Query("""
            update Offer o set o.status = OfferStatus.ACCEPTED
            where o.id = :id and o.riderId = :riderId and o.status = OfferStatus.OFFERED and o.expiresAt > :now""")
    int accept(UUID id, UUID riderId, Instant now);

    @Modifying
    @Query("""
            update Offer o set o.status = OfferStatus.REJECTED
            where o.id = :id and o.riderId = :riderId and o.status = OfferStatus.OFFERED""")
    int reject(UUID id, UUID riderId);

    @Modifying
    @Query("""
            update Offer o set o.status = OfferStatus.EXPIRED
            where o.id = :id and o.status = OfferStatus.OFFERED and o.expiresAt <= :now""")
    int expire(UUID id, Instant now);

    /** For a rider who goes offline: the order need not wait for the 15 seconds to end. */
    @Modifying
    @Query("""
            update Offer o set o.status = OfferStatus.REJECTED
            where o.riderId = :riderId and o.status = OfferStatus.OFFERED""")
    int rejectAllOf(UUID riderId);

    // ---- Questions ----

    @Query("select o.id from Offer o where o.status = OfferStatus.OFFERED and o.expiresAt <= :now")
    List<UUID> findExpired(Instant now);

    Optional<Offer> findByRiderIdAndStatusAndExpiresAtAfter(UUID riderId, OfferStatus status, Instant now);

    boolean existsByOrderIdAndStatus(UUID orderId, OfferStatus status);

    boolean existsByRiderIdAndStatus(UUID riderId, OfferStatus status);

    List<Offer> findByOrderIdIn(Collection<UUID> orderIds);

    /** The riders who were asked about this order a short while ago, so we do not ask them again at once. */
    @Query("select o.riderId from Offer o where o.orderId = :orderId and o.offeredAt > :time")
    Set<UUID> findRidersAskedSince(UUID orderId, Instant time);

    /** Like the lock of the OutboxRelay: only one copy of this service hands out offers at a time. */
    @Query(value = "select pg_try_advisory_xact_lock(727005)", nativeQuery = true)
    boolean tryQueueLock();
}
