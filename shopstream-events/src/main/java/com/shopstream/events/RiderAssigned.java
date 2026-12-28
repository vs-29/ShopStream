package com.shopstream.events;

import java.util.UUID;

/** A rider will bring this order. Order shows the name and phone to the customer. */
public record RiderAssigned(UUID orderId, UUID riderId, String riderName, String riderPhone) {

    public static final String TYPE = "RiderAssigned";
}
