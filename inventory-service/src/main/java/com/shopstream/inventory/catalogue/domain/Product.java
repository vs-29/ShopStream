package com.shopstream.inventory.catalogue.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "products")
public class Product {

    @Id
    private UUID id;

    private String sku;
    private String name;
    private Long categoryId;
    private String unitSize;
    private long price;
    private String imageUrl;
    private boolean hidden;
    private Instant createdAt;

    // for Hibernate
    protected Product() {
    }

    // for us
    public Product(String sku, String name, Long categoryId, String unitSize,
                   long price, String imageUrl, Instant createdAt) {
        this.id = UUID.randomUUID();
        this.sku = sku;
        this.name = name;
        this.categoryId = categoryId;
        this.unitSize = unitSize;
        this.price = price;
        this.imageUrl = imageUrl;
        this.hidden = false;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public String getSku() {
        return sku;
    }

    public String getName() {
        return name;
    }

    public Long getCategoryId() {
        return categoryId;
    }

    public String getUnitSize() {
        return unitSize;
    }

    public long getPrice() {
        return price;
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public boolean isHidden() {
        return hidden;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void hide() {
        this.hidden = true;
    }

    public void edit(String name, Long categoryId, String unitSize, long price, String imageUrl) {
        this.name = name;
        this.categoryId = categoryId;
        this.unitSize = unitSize;
        this.price = price;
        this.imageUrl = imageUrl;
    }
}