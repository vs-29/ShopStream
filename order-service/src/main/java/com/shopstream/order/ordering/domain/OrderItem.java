package com.shopstream.order.ordering.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/** One line of an order. Name and price are copies, so an old order never changes when the product does. */
@Entity
@Table(name = "order_items")
public class OrderItem {

    @Id
    private UUID id;

    private UUID productId;
    private String name;
    private int quantity;
    private long unitPrice;

    // for Hibernate
    protected OrderItem() {
    }

    // for us
    public OrderItem(UUID productId, String name, int quantity, long unitPrice) {
        this.id = UUID.randomUUID();
        this.productId = productId;
        this.name = name;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
    }

    public UUID getProductId() {
        return productId;
    }

    public String getName() {
        return name;
    }

    public int getQuantity() {
        return quantity;
    }

    public long getUnitPrice() {
        return unitPrice;
    }
}
