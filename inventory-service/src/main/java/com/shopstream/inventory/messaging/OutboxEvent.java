package com.shopstream.inventory.messaging;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;

/** One event waiting in the outbox table. publishedAt is empty until Kafka has it. */
@Entity
@Table(name = "outbox")
public class OutboxEvent implements Persistable<UUID> {

    @Id
    private UUID id;

    // PostgreSQL numbers the rows 1, 2, 3..., so we can send them in the order they were saved
    @Column(insertable = false, updatable = false)
    private Long seq;

    private UUID aggregateId;
    private String eventType;

    // the whole envelope as JSON text, stored in a JSONB column
    @JdbcTypeCode(SqlTypes.JSON)
    private String payload;

    private Instant createdAt;
    private Instant publishedAt;

    // for Hibernate
    protected OutboxEvent() {
    }

    // for us
    public OutboxEvent(UUID id, UUID aggregateId, String eventType, String payload, Instant createdAt) {
        this.id = id;
        this.aggregateId = aggregateId;
        this.eventType = eventType;
        this.payload = payload;
        this.createdAt = createdAt;
    }

    /** Kafka confirmed it has this event, so the relay will not send it again. */
    public void markPublished(Instant now) {
        this.publishedAt = now;
    }

    @Override
    public UUID getId() {
        return id;
    }

    /** save() is only used for new rows, so always INSERT. */
    @Override
    public boolean isNew() {
        return true;
    }

    public UUID getAggregateId() {
        return aggregateId;
    }

    public String getEventType() {
        return eventType;
    }

    public String getPayload() {
        return payload;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }
}
