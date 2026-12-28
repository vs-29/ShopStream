package com.shopstream.order.ordering.domain;

/** Why an order was cancelled. */
public enum CancelReason {
    OUT_OF_STOCK,
    PRICE_CHANGED,
    PAYMENT_FAILED
}
