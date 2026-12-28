package com.shopstream.events;

import java.time.Instant;
import java.util.UUID;

/**
 * The "envelope" around every event. T is the letter inside, for example OrderPlaced.
 * eventId is different for every event, so a receiver can tell when it gets the same one twice.
 */
public record EventEnvelope<T>(
        UUID eventId,
        String eventType,
        int eventVersion,
        Instant occurredAt,
        String correlationId,
        UUID aggregateId,
        T payload) {
}
