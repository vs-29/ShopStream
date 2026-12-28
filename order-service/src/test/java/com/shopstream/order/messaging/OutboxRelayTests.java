package com.shopstream.order.messaging;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;

/** A unit test: no Spring and no Docker. Mockito plays the part of the database and of a broken Kafka. */
class OutboxRelayTests {

    OutboxRepository outbox = mock();
    KafkaTemplate<String, String> kafka = mock();
    OutboxRelay relay = new OutboxRelay(outbox, kafka, Clock.systemUTC());

    @Test
    void ifAnotherRelayIsSendingWeDoNothing() {
        when(outbox.tryRelayLock()).thenReturn(false);
        relay.sendWaiting();
        verify(outbox, never()).findTop100ByPublishedAtIsNullOrderBySeqAsc();
    }

    @Test
    void ifKafkaIsDownTheEventsStayInTheOutbox() {
        OutboxEvent first = event();
        OutboxEvent second = event();
        when(outbox.tryRelayLock()).thenReturn(true);
        when(outbox.findTop100ByPublishedAtIsNullOrderBySeqAsc()).thenReturn(List.of(first, second));
        when(kafka.send(any(), any(), any()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("Kafka is down")));

        relay.sendWaiting();

        assertNull(first.getPublishedAt());
        assertNull(second.getPublishedAt());
        verify(kafka, times(1)).send(any(), any(), any()); // it stopped after the first failure
    }

    private OutboxEvent event() {
        return new OutboxEvent(UUID.randomUUID(), UUID.randomUUID(), "Test", "{}", Instant.now());
    }
}
