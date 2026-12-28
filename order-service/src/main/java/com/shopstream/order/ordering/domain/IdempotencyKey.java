package com.shopstream.order.ordering.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/** Remembers which order a "Place order" tap created. Two-part key, like StoreStock.Key. */
@Entity
@Table(name = "idempotency_keys")
@IdClass(IdempotencyKey.Key.class)
public class IdempotencyKey implements Persistable<IdempotencyKey.Key> {

    @Id
    private UUID customerId;

    @Id
    private String requestKey;

    private String requestHash;
    private UUID orderId;
    private Instant createdAt;

    // for Hibernate
    protected IdempotencyKey() {
    }

    // for us
    public IdempotencyKey(UUID customerId, String requestKey, String requestHash, UUID orderId, Instant createdAt) {
        this.customerId = customerId;
        this.requestKey = requestKey;
        this.requestHash = requestHash;
        this.orderId = orderId;
        this.createdAt = createdAt;
    }

    public record Key(UUID customerId, String requestKey) {
    }

    @Override
    public Key getId() {
        return new Key(customerId, requestKey);
    }

    /** Always INSERT, never UPDATE. If the row already exists, the database refuses and nothing is saved. */
    @Override
    public boolean isNew() {
        return true;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public UUID getOrderId() {
        return orderId;
    }
}
