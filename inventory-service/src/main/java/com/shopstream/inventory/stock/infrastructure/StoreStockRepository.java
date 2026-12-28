package com.shopstream.inventory.stock.infrastructure;

import com.shopstream.inventory.stock.domain.StoreStock;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface StoreStockRepository extends JpaRepository<StoreStock, StoreStock.Key> {

    List<StoreStock> findByStoreId(Long storeId);

    @Query("select s from StoreStock s where s.storeId = :storeId and s.availableQty < s.lowStockThreshold")
    List<StoreStock> findLowStock(Long storeId);
}