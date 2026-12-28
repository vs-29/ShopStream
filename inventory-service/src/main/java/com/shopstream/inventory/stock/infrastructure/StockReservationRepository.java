package com.shopstream.inventory.stock.infrastructure;

import com.shopstream.inventory.stock.domain.StockReservation;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockReservationRepository extends JpaRepository<StockReservation, UUID> {

    Optional<StockReservation> findByOrderId(UUID orderId);
}
