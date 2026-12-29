package com.shopstream.delivery.riders.application;

import java.util.UUID;

/** A note inside this service: "this rider, or their delivery, changed". It never goes to Kafka. */
public record RiderChanged(UUID riderId) {

    /** For a change that belongs to no rider, such as a new order in the queue. Only admins hear it. */
    public static RiderChanged onlyForAdmins() {
        return new RiderChanged(null);
    }
}
