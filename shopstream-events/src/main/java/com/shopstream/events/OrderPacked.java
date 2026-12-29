package com.shopstream.events;

import java.util.UUID;

/** The bag is ready at the counter, so the rider may pick it up. */
public record OrderPacked(UUID orderId, Long storeId) {

    public static final String TYPE = "OrderPacked";
}
