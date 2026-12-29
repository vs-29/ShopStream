package com.shopstream.events;

import java.time.Instant;
import java.util.UUID;

/** The rider has the bag. Order moves the order to OUT_FOR_DELIVERY. */
public record DeliveryPickedUp(UUID orderId, UUID riderId, Instant pickedUpAt) {

    public static final String TYPE = "DeliveryPickedUp";
}
