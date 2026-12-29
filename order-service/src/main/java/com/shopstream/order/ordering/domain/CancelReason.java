package com.shopstream.order.ordering.domain;

/** Why an order was cancelled. */
public enum CancelReason {
    OUT_OF_STOCK,
    PRICE_CHANGED,
    PAYMENT_FAILED,
    /** Nobody told us in time whether the order was paid. */
    TIMEOUT
}
