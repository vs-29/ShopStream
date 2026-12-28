package com.shopstream.inventory.stock.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The items set aside for one order. We keep the lines so we can put back exactly what was taken. */
@Entity
@Table(name = "stock_reservations")
public class StockReservation {

    public enum Status {
        RESERVED,
        RELEASED,
        COMMITTED
    }

    @Id
    private UUID id;

    private UUID orderId;
    private Long storeId;

    @Enumerated(EnumType.STRING)
    private Status status;

    private Instant createdAt;

    // small rows that belong to this reservation and live in their own table
    @ElementCollection
    @CollectionTable(name = "reservation_lines", joinColumns = @JoinColumn(name = "reservation_id"))
    private List<Line> lines;

    @Embeddable
    public record Line(UUID productId, int quantity) {
    }

    // for Hibernate
    protected StockReservation() {
    }

    // for us
    public StockReservation(UUID orderId, Long storeId, List<Line> lines, Instant createdAt) {
        this.id = UUID.randomUUID();
        this.orderId = orderId;
        this.storeId = storeId;
        this.status = Status.RESERVED;
        this.lines = lines;
        this.createdAt = createdAt;
    }

    /** The items are back on the shelf. */
    public void markReleased() {
        this.status = Status.RELEASED;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public Long getStoreId() {
        return storeId;
    }

    public Status getStatus() {
        return status;
    }

    public List<Line> getLines() {
        return lines;
    }
}
