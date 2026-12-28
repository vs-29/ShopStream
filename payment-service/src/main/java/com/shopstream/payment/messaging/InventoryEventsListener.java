package com.shopstream.payment.messaging;

import com.shopstream.events.EventEnvelope;
import com.shopstream.events.StockReserved;
import com.shopstream.events.Topics;
import com.shopstream.payment.payments.application.PaymentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Hears that stock is reserved, and starts the payment. Works like the listeners in the other services. */
@Component
public class InventoryEventsListener {

    static final String GROUP = "payment-service";

    private static final Logger log = LoggerFactory.getLogger(InventoryEventsListener.class);

    private final ProcessedEvents processed;
    private final PaymentService payments;
    private final JsonMapper json;

    public InventoryEventsListener(ProcessedEvents processed, PaymentService payments, JsonMapper json) {
        this.processed = processed;
        this.payments = payments;
        this.json = json;
    }

    @KafkaListener(topics = Topics.INVENTORY_EVENTS, groupId = GROUP)
    @Transactional
    public void onEvent(String message) {
        EventEnvelope<JsonNode> event = json.readValue(message, new TypeReference<>() { });
        if (event.correlationId() != null) {
            MDC.put("correlationId", event.correlationId());
        }
        try {
            if (!processed.addIfNew(event.eventId(), GROUP)) {
                log.info("Event {} was already handled, skipping it", event.eventId());
                return;
            }
            if (StockReserved.TYPE.equals(event.eventType())) {
                payments.pay(json.treeToValue(event.payload(), StockReserved.class));
            }
        } finally {
            MDC.remove("correlationId");
        }
    }
}
