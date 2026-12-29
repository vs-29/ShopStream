package com.shopstream.events;

import java.time.Instant;
import java.util.UUID;

/** The customer has the bag. Order moves the order to DELIVERED. */
public record DeliveryCompleted(UUID orderId, UUID riderId, Instant deliveredAt) {

    public static final String TYPE = "DeliveryCompleted";
}
