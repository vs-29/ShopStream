package com.shopstream.delivery.deliveries.domain;

import com.shopstream.events.OrderConfirmed;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/** Bringing one order to one customer. The address and the customer are copies, so we never have to ask Order. */
@Entity
@Table(name = "deliveries")
public class Delivery {

    private static final int MAX_OTP_ATTEMPTS = 5;

    @Id
    private UUID id;

    private UUID orderId;
    private Long orderNumber;
    private Long storeId;
    private UUID customerId;
    private String dropAddress;
    private String customerName;
    private String customerPhone;
    private int itemCount;
    private long amountToCollect;

    // empty until an admin assigns a rider
    private UUID riderId;

    @Enumerated(EnumType.STRING)
    private DeliveryStatus status;

    // true once the order is packed. Not a status: a rider can be assigned before or after it.
    private boolean readyForPickup;

    // the customer's delivery code, scrambled. Empty for orders from before the code existed.
    private String otpHash;

    // wrong codes so far
    private int otpAttempts;

    private Instant createdAt;

    @Version
    private Long version;

    // for Hibernate
    protected Delivery() {
    }

    // for us
    public Delivery(OrderConfirmed order, Instant createdAt) {
        this.id = UUID.randomUUID();
        this.orderId = order.orderId();
        this.orderNumber = order.orderNumber();
        this.storeId = order.storeId();
        this.customerId = order.customerId();
        this.dropAddress = order.dropAddress();
        this.customerName = order.customerName();
        this.customerPhone = order.customerPhone();
        this.itemCount = order.itemCount();
        this.amountToCollect = order.amountToCollect();
        this.otpHash = order.otpHash();
        this.status = DeliveryStatus.UNASSIGNED;
        this.createdAt = createdAt;
    }

    /** The only way to change the status, so no delivery can skip a step. */
    public void moveTo(DeliveryStatus next) {
        if (!status.canMoveTo(next)) {
            throw new IllegalStateException("A delivery cannot go from " + status + " to " + next);
        }
        this.status = next;
    }

    public void assignTo(UUID riderId) {
        moveTo(DeliveryStatus.ASSIGNED);
        this.riderId = riderId;
    }

    public void markReadyForPickup() {
        this.readyForPickup = true;
    }

    /** The customer has the bag, so the code is no longer needed. */
    public void complete() {
        moveTo(DeliveryStatus.DELIVERED);
        this.otpHash = null;
    }

    public void countWrongOtp() {
        this.otpAttempts++;
    }

    public void unlockOtp() {
        this.otpAttempts = 0;
    }

    public boolean needsOtp() {
        return otpHash != null;
    }

    public int otpTriesLeft() {
        return MAX_OTP_ATTEMPTS - otpAttempts;
    }

    public boolean isOtpLocked() {
        return needsOtp() && otpTriesLeft() <= 0;
    }

    public String getOtpHash() {
        return otpHash;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public Long getOrderNumber() {
        return orderNumber;
    }

    public String getDropAddress() {
        return dropAddress;
    }

    public String getCustomerName() {
        return customerName;
    }

    public String getCustomerPhone() {
        return customerPhone;
    }

    public int getItemCount() {
        return itemCount;
    }

    public long getAmountToCollect() {
        return amountToCollect;
    }

    public UUID getRiderId() {
        return riderId;
    }

    public DeliveryStatus getStatus() {
        return status;
    }

    public boolean isReadyForPickup() {
        return readyForPickup;
    }
}
