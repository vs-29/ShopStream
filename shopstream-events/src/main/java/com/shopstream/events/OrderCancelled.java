package com.shopstream.events;

import java.util.UUID;

/**
 * An order ended without a delivery. Inventory uses this to put reserved stock back, and Payment to give money back.
 * totalAmount is in paise. It is empty in events from before the time limit existed.
 */
public record OrderCancelled(UUID orderId, String reason, String previousStatus, Long totalAmount) {

    public static final String TYPE = "OrderCancelled";

    /** The reason when an order waited too long. Only then is it unclear whether Payment took the money. */
    public static final String TIMEOUT = "TIMEOUT";
}
