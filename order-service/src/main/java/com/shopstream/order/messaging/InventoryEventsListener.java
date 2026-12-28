package com.shopstream.order.messaging;

import com.shopstream.events.EventEnvelope;
import com.shopstream.events.StockRejected;
import com.shopstream.events.StockReserved;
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

/** Hears what Inventory decided about an order. Works like OrderEventsListener in the Inventory service. */
@Component
public class InventoryEventsListener {

    static final String GROUP = "order-service";

    private static final Logger log = LoggerFactory.getLogger(InventoryEventsListener.class);

    private final ProcessedEvents processed;
    private final OrderService orders;
    private final JsonMapper json;

    public InventoryEventsListener(ProcessedEvents processed, OrderService orders, JsonMapper json) {
        this.processed = processed;
        this.orders = orders;
        this.json = json;
    }

    @KafkaListener(topics = Topics.INVENTORY_EVENTS, groupId = GROUP)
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
                case StockRejected.TYPE -> orders.stockRejected(json.treeToValue(event.payload(), StockRejected.class));
                // the order stays PLACED until it is paid, see PaymentEventsListener
                case StockReserved.TYPE -> log.info("Stock is reserved for order {}", event.aggregateId());
                default -> log.debug("Nothing to do for {}", event.eventType());
            }
        } finally {
            MDC.remove(CorrelationIdFilter.MDC_KEY);
        }
    }
}
