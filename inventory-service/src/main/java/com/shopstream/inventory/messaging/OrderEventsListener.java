package com.shopstream.inventory.messaging;

import com.shopstream.events.EventEnvelope;
import com.shopstream.events.OrderCancelled;
import com.shopstream.events.OrderPlaced;
import com.shopstream.events.Topics;
import com.shopstream.inventory.stock.application.ReservationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Spring calls onEvent once for every message in the order.events topic. */
@Component
public class OrderEventsListener {

    static final String GROUP = "inventory-service";

    private static final Logger log = LoggerFactory.getLogger(OrderEventsListener.class);

    private final ProcessedEvents processed;
    private final OrderPlacedHandler orderPlaced;
    private final ReservationService reservations;
    private final JsonMapper json;

    public OrderEventsListener(ProcessedEvents processed, OrderPlacedHandler orderPlaced,
                               ReservationService reservations, JsonMapper json) {
        this.processed = processed;
        this.orderPlaced = orderPlaced;
        this.reservations = reservations;
        this.json = json;
    }

    // Try again when another order changed the same stock first. 2 retries after the first try: 3 tries in total.
    @Retryable(includes = OptimisticLockingFailureException.class, maxRetries = 2, delay = 50, jitter = 150)
    @KafkaListener(topics = Topics.ORDER_EVENTS, groupId = GROUP)
    @Transactional
    public void onEvent(String message) {
        // JsonNode: we do not know what is inside until we have read eventType
        EventEnvelope<JsonNode> event = json.readValue(message, new TypeReference<>() { });
        MDC.put("correlationId", event.correlationId());
        try {
            // YOUR TURN, part 3: skip an event we have already handled.
            //   - Call processed.addIfNew(event.eventId(), GROUP).
            //   - If it answers false, this is a repeat: log.info(...) and return.
            //   Why does this need the same @Transactional as the work below?
            //   Think: we write "handled", then handle(...) fails. What must happen to that row?

            if(!processed.addIfNew(event.eventId(), GROUP)){
                log.info("Event {} was already handled, skipping it", event.eventId());
                return;
            }

            switch (event.eventType()) {
                case OrderPlaced.TYPE -> orderPlaced.handle(json.treeToValue(event.payload(), OrderPlaced.class));
                case OrderCancelled.TYPE -> reservations.release(event.aggregateId());
                default -> log.debug("Nothing to do for {}", event.eventType());
            }
        } finally {
            MDC.remove("correlationId");
        }
    }
}
