package com.shopstream.inventory.messaging;

import com.shopstream.events.OrderPlaced;
import com.shopstream.inventory.stock.application.ReservationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** What Inventory does about a new order: reserve its stock. */
@Component
public class OrderPlacedHandler {

    private static final Logger log = LoggerFactory.getLogger(OrderPlacedHandler.class);

    private final ReservationService reservations;

    public OrderPlacedHandler(ReservationService reservations) {
        this.reservations = reservations;
    }

    public void handle(OrderPlaced order) {
        log.info("Order {} arrived with {} lines", order.orderId(), order.lines().size());
        reservations.reserve(order);
    }
}
