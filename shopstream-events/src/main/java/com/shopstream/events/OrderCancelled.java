package com.shopstream.events;

import java.util.UUID;

/** An order ended without a delivery. Inventory uses this to put reserved stock back. */
public record OrderCancelled(UUID orderId, String reason, String previousStatus) {

    public static final String TYPE = "OrderCancelled";
}
