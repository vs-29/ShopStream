package com.shopstream.payment.payments.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/** What happened when we tried to take the money for one order. amount is in paise. */
@Entity
@Table(name = "payments")
public class Payment {

    @Id
    private UUID id;

    private UUID orderId;
    private long amount;

    @Enumerated(EnumType.STRING)
    private PaymentStatus status;

    // the gateway's own number for this payment. Empty when it never answered.
    private String gatewayRef;

    private Instant createdAt;

    @Version
    private Long version;

    // for Hibernate
    protected Payment() {
    }

    // for us
    public Payment(UUID orderId, long amount, PaymentStatus status, String gatewayRef, Instant createdAt) {
        this.id = UUID.randomUUID();
        this.orderId = orderId;
        this.amount = amount;
        this.status = status;
        this.gatewayRef = gatewayRef;
        this.createdAt = createdAt;
    }

    /** The order is cancelled. From now on VoidJob asks the gateway to give the money back, until that works. */
    public void startVoiding() {
        this.status = PaymentStatus.VOIDING;
    }

    /** The gateway confirmed that this payment is cancelled. */
    public void markVoided() {
        this.status = PaymentStatus.VOIDED;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public long getAmount() {
        return amount;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public String getGatewayRef() {
        return gatewayRef;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
