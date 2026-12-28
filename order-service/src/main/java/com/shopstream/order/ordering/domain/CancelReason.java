package com.shopstream.order.ordering.domain;

/** Why an order was cancelled. P5 adds the payment reasons. */
public enum CancelReason {
    OUT_OF_STOCK,
    PRICE_CHANGED
}
