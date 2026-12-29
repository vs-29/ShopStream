package com.shopstream.delivery.deliveries.infrastructure;

import com.shopstream.delivery.deliveries.domain.Delivery;
import com.shopstream.delivery.deliveries.domain.DeliveryStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface DeliveryRepository extends JpaRepository<Delivery, UUID> {

    Optional<Delivery> findByOrderId(UUID orderId);

    boolean existsByOrderId(UUID orderId);

    List<Delivery> findByStatus(DeliveryStatus status);

    List<Delivery> findByStatusOrderByCreatedAt(DeliveryStatus status);

    /** The queue of orders that need a rider, oldest first. An order that a rider is being asked about is left out. */
    @Query("""
            select d from Delivery d where d.status = DeliveryStatus.UNASSIGNED
            and not exists (select 1 from Offer o where o.orderId = d.orderId and o.status = OfferStatus.OFFERED)
            order by d.createdAt""")
    List<Delivery> findWithoutRiderOrOffer();

    Optional<Delivery> findFirstByRiderIdAndStatusInOrderByCreatedAt(UUID riderId, Collection<DeliveryStatus> statuses);
}
