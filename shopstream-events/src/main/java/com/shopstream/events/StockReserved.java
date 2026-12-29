package com.shopstream.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Inventory set aside every item of the order. Payment uses totalAmount, so it never has to ask Order.
 * payBefore is copied from OrderPlaced. It is empty in events from before the time limit existed.
 */
public record StockReserved(UUID orderId, UUID reservationId, long totalAmount, Instant payBefore) {

    public static final String TYPE = "StockReserved";
}
