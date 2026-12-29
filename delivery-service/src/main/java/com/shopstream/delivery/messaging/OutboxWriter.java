package com.shopstream.delivery.messaging;

import com.shopstream.events.EventEnvelope;
import java.time.Clock;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Puts an event in the outbox table. It does not talk to Kafka: the OutboxRelay does that later. */
@Component
public class OutboxWriter {

    private final OutboxRepository outbox;
    private final JsonMapper json;
    private final Clock clock;

    public OutboxWriter(OutboxRepository outbox, JsonMapper json, Clock clock) {
        this.outbox = outbox;
        this.json = json;
        this.clock = clock;
    }

    /** MANDATORY: refuse to run unless the caller already started a transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void add(String eventType, UUID aggregateId, Object payload) {
        var envelope = new EventEnvelope<>(UUID.randomUUID(), eventType, 1, clock.instant(),
                MDC.get(CorrelationIdFilter.MDC_KEY), aggregateId, payload);
        outbox.save(new OutboxEvent(envelope.eventId(), aggregateId, eventType,
                json.writeValueAsString(envelope), envelope.occurredAt()));
    }
}
