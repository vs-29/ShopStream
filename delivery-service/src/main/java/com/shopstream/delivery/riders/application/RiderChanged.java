package com.shopstream.delivery.riders.application;

import java.util.UUID;

/** A note inside this service: "this rider, or their delivery, changed". It never goes to Kafka. */
public record RiderChanged(UUID riderId) {
}
