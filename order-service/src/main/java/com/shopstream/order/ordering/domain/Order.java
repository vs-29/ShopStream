package com.shopstream.order.ordering.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "orders")
public class Order {

    @Id
    private UUID id;

    private Long orderNumber;
    private UUID customerId;
    private Long storeId;
    private String deliveryAddress;

    @Enumerated(EnumType.STRING)
    private OrderStatus status;

    // empty unless the order is cancelled
    @Enumerated(EnumType.STRING)
    private CancelReason cancelReason;

    // the item that was out of stock or changed its price; empty when the payment was the problem
    private UUID cancelledProductId;

    // empty until an admin assigns a rider. A field and not a status: it can happen before or after packing.
    private UUID riderId;
    private String riderName;
    private String riderPhone;

    // the code the customer tells the rider at the door. Only the customer may see it, see OrderResponse.
    private String deliveryOtp;

    private long total;
    private Instant createdAt;

    // one order has many items; saving the order saves its items too
    @OneToMany(cascade = CascadeType.ALL)
    @JoinColumn(name = "order_id", nullable = false)
    private List<OrderItem> items;

    @Version
    private Long version;

    // for Hibernate
    protected Order() {
    }

    // for us
    public Order(Long orderNumber, UUID customerId, Long storeId, String deliveryAddress,
                 List<OrderItem> items, Instant createdAt) {
        this.id = UUID.randomUUID();
        this.orderNumber = orderNumber;
        this.customerId = customerId;
        this.storeId = storeId;
        this.deliveryAddress = deliveryAddress;
        this.items = items;
        this.total = items.stream().mapToLong(i -> i.getUnitPrice() * i.getQuantity()).sum();
        this.status = OrderStatus.PLACED;
        this.createdAt = createdAt;
    }

    /** The only way to change the status, so no order can skip a step. */
    public void moveTo(OrderStatus next) {
        if (!status.canMoveTo(next)) {
            throw new IllegalStateException("An order cannot go from " + status + " to " + next);
        }
        this.status = next;
        if (next == OrderStatus.DELIVERED || next == OrderStatus.CANCELLED) {
            this.deliveryOtp = null; // it has done its job
        }
    }

    /** The order is paid. From now on it has a delivery code. */
    public void confirm(String deliveryOtp) {
        moveTo(OrderStatus.CONFIRMED);
        this.deliveryOtp = deliveryOtp;
    }

    /** productId is the item that caused it, or null when no single item did. */
    public void cancel(CancelReason reason, UUID productId) {
        moveTo(OrderStatus.CANCELLED);
        this.cancelReason = reason;
        this.cancelledProductId = productId;
    }

    public void setRider(UUID id, String name, String phone) {
        this.riderId = id;
        this.riderName = name;
        this.riderPhone = phone;
    }

    public UUID getId() {
        return id;
    }

    public Long getOrderNumber() {
        return orderNumber;
    }

    public UUID getCustomerId() {
        return customerId;
    }

    public Long getStoreId() {
        return storeId;
    }

    public String getDeliveryAddress() {
        return deliveryAddress;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public CancelReason getCancelReason() {
        return cancelReason;
    }

    public UUID getCancelledProductId() {
        return cancelledProductId;
    }

    public UUID getRiderId() {
        return riderId;
    }

    public String getRiderName() {
        return riderName;
    }

    public String getRiderPhone() {
        return riderPhone;
    }

    public String getDeliveryOtp() {
        return deliveryOtp;
    }

    public long getTotal() {
        return total;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Long getVersion() {
        return version;
    }

    public List<OrderItem> getItems() {
        return items;
    }
}
