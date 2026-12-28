package com.shopstream.inventory.stock.infrastructure;

import com.shopstream.inventory.stock.domain.StoreStock;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface StoreStockRepository extends JpaRepository<StoreStock, StoreStock.Key> {

    List<StoreStock> findByStoreId(Long storeId);

    // Always the same order (by product id), so two orders with the same items never wait for each other in a circle
    List<StoreStock> findByStoreIdAndProductIdInOrderByProductId(Long storeId, Collection<UUID> productIds);

    @Query("select s from StoreStock s where s.storeId = :storeId and s.availableQty < s.lowStockThreshold")
    List<StoreStock> findLowStock(Long storeId);
}