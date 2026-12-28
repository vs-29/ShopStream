package com.shopstream.inventory.messaging;

import com.shopstream.events.OrderPlaced;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** What Inventory does about a new order. For now it only logs. P4 reserves the stock here. */
@Component
public class OrderPlacedHandler {

    private static final Logger log = LoggerFactory.getLogger(OrderPlacedHandler.class);

    public void handle(OrderPlaced order) {
        log.info("Order {} arrived with {} lines", order.orderId(), order.lines().size());
    }
}
