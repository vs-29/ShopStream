package com.shopstream.delivery.messaging;

import com.shopstream.delivery.deliveries.application.DeliveryService;
import com.shopstream.events.EventEnvelope;
import com.shopstream.events.OrderConfirmed;
import com.shopstream.events.OrderPacked;
import com.shopstream.events.Topics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Hears that an order is paid, and later that it is packed. Works like the listeners in the other services. */
@Component
public class OrderEventsListener {

    static final String GROUP = "delivery-service";

    private static final Logger log = LoggerFactory.getLogger(OrderEventsListener.class);

    private final ProcessedEvents processed;
    private final DeliveryService deliveries;
    private final JsonMapper json;

    public OrderEventsListener(ProcessedEvents processed, DeliveryService deliveries, JsonMapper json) {
        this.processed = processed;
        this.deliveries = deliveries;
        this.json = json;
    }

    @KafkaListener(topics = Topics.ORDER_EVENTS, groupId = GROUP)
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
                case OrderConfirmed.TYPE ->
                        deliveries.orderConfirmed(json.treeToValue(event.payload(), OrderConfirmed.class));
                case OrderPacked.TYPE -> deliveries.orderPacked(json.treeToValue(event.payload(), OrderPacked.class));
                default -> log.debug("Nothing to do for {}", event.eventType());
            }
        } finally {
            MDC.remove(CorrelationIdFilter.MDC_KEY);
        }
    }
}
