package com.shopstream.events;

import java.util.UUID;

/** Inventory set aside every item of the order. Payment uses totalAmount (P5), so it never has to ask Order. */
public record StockReserved(UUID orderId, UUID reservationId, long totalAmount) {

    public static final String TYPE = "StockReserved";
}
