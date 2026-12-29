package com.shopstream.delivery.offers.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * One rider is asked about one order, until expiresAt.
 * There is no method to change the status here. OfferRepository does that, with an UPDATE that only one can win.
 */
@Entity
@Table(name = "offers")
public class Offer {

    @Id
    private UUID id;

    private UUID orderId;
    private UUID riderId;

    @Enumerated(EnumType.STRING)
    private OfferStatus status;

    private Instant offeredAt;
    private Instant expiresAt;

    // for Hibernate
    protected Offer() {
    }

    // for us
    public Offer(UUID orderId, UUID riderId, Instant offeredAt, Instant expiresAt) {
        this.id = UUID.randomUUID();
        this.orderId = orderId;
        this.riderId = riderId;
        this.status = OfferStatus.OFFERED;
        this.offeredAt = offeredAt;
        this.expiresAt = expiresAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public UUID getRiderId() {
        return riderId;
    }

    public OfferStatus getStatus() {
        return status;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}
