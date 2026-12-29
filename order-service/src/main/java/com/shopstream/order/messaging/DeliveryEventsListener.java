package com.shopstream.order.messaging;

import com.shopstream.events.DeliveryCompleted;
import com.shopstream.events.DeliveryPickedUp;
import com.shopstream.events.EventEnvelope;
import com.shopstream.events.RiderAssigned;
import com.shopstream.events.Topics;
import com.shopstream.order.ordering.application.OrderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Hears what the rider does with an order. Works like InventoryEventsListener. */
@Component
public class DeliveryEventsListener {

    // its own group, so a problem with one topic never makes the other listener pause
    static final String GROUP = "order-service-deliveries";

    private static final Logger log = LoggerFactory.getLogger(DeliveryEventsListener.class);

    private final ProcessedEvents processed;
    private final OrderService orders;
    private final JsonMapper json;

    public DeliveryEventsListener(ProcessedEvents processed, OrderService orders, JsonMapper json) {
        this.processed = processed;
        this.orders = orders;
        this.json = json;
    }

    @KafkaListener(topics = Topics.DELIVERY_EVENTS, groupId = GROUP)
    @Transactional
    public void onEvent(String message) {
        EventEnvelope<JsonNode> event = json.readValue(message, new TypeReference<>() { });
        if (event.correlationId() != null) {
            MDC.put(CorrelationIdFilter.MDC_KEY, event.correlationId());
        }
        try {
            if (!processed.addIfNew(event.eventId(), GROUP)) {
                log.info("Event {} was already handled, skipping it", event.eventId());
                return;
            }
            switch (event.eventType()) {
                case RiderAssigned.TYPE ->
                        orders.riderAssigned(json.treeToValue(event.payload(), RiderAssigned.class));
                case DeliveryPickedUp.TYPE ->
                        orders.pickedUp(json.treeToValue(event.payload(), DeliveryPickedUp.class));
                case DeliveryCompleted.TYPE ->
                        orders.delivered(json.treeToValue(event.payload(), DeliveryCompleted.class));
                default -> log.debug("Nothing to do for {}", event.eventType());
            }
        } finally {
            MDC.remove(CorrelationIdFilter.MDC_KEY);
        }
    }
}
