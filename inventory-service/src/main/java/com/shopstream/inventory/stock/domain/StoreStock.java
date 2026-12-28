package com.shopstream.inventory.stock.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.UUID;

@Entity
@Table(name = "store_stock")
@IdClass(StoreStock.Key.class)
public class StoreStock {

    @Id
    private Long storeId;

    @Id
    private UUID productId;

    private int availableQty;

    private int lowStockThreshold;

    @Version
    private Long version;

    // for Hibernate
    protected StoreStock() {
    }

    // for us
    public StoreStock(Long storeId, UUID productId) {
        this.storeId = storeId;
        this.productId = productId;
        this.availableQty = 0;
        this.lowStockThreshold = 5;
    }

    public void change(int amount) {
        this.availableQty = this.availableQty + amount;
    }

    public record Key(Long storeId, UUID productId) {
    }

    public Long getStoreId() {
        return storeId;
    }

    public UUID getProductId() {
        return productId;
    }

    public int getAvailableQty() {
        return availableQty;
    }

    public int getLowStockThreshold() {
        return lowStockThreshold;
    }
}