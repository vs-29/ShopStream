package com.shopstream.inventory.messaging;

import com.shopstream.events.EventEnvelope;
import com.shopstream.events.OrderPlaced;
import com.shopstream.events.Topics;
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
    private final JsonMapper json;

    public OrderEventsListener(ProcessedEvents processed, OrderPlacedHandler orderPlaced, JsonMapper json) {
        this.processed = processed;
        this.orderPlaced = orderPlaced;
        this.json = json;
    }

    // ---- P4, YOUR TURN, part 2: try again when another order changed the same stock first ----

     @Retryable(includes = OptimisticLockingFailureException.class, maxRetries = 3, delay = 50, jitter = 150)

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

            // later phases add more event types to this topic; we ignore the ones we do not need
            if (OrderPlaced.TYPE.equals(event.eventType())) {
                orderPlaced.handle(json.treeToValue(event.payload(), OrderPlaced.class));
            }
        } finally {
            MDC.remove("correlationId");
        }
    }
}
