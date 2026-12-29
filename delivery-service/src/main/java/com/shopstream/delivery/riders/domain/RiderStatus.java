package com.shopstream.delivery.riders.domain;

public enum RiderStatus {
    /** Not working now. Gets no orders. */
    OFFLINE,
    /** Online and free. Only these riders can be assigned. */
    AVAILABLE,
    /** Has an order. Gets no second one until it is delivered. */
    ON_DELIVERY
}
