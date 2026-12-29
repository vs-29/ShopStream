package com.shopstream.delivery.deliveries.infrastructure;

import com.shopstream.delivery.deliveries.domain.Delivery;
import com.shopstream.delivery.deliveries.domain.DeliveryStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeliveryRepository extends JpaRepository<Delivery, UUID> {

    Optional<Delivery> findByOrderId(UUID orderId);

    boolean existsByOrderId(UUID orderId);

    List<Delivery> findByStatus(DeliveryStatus status);

    Optional<Delivery> findFirstByRiderIdAndStatusInOrderByCreatedAt(UUID riderId, Collection<DeliveryStatus> statuses);
}
