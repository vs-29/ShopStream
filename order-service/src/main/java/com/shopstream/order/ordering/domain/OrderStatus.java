package com.shopstream.order.ordering.domain;

/** The steps of an order, and which step may follow which. */
public enum OrderStatus {
    PLACED,
    CONFIRMED,
    PACKING,
    PACKED,
    OUT_FOR_DELIVERY,
    DELIVERED,
    CANCELLED;

    public boolean canMoveTo(OrderStatus next) {
        return switch (this) {
            case PLACED -> next == CONFIRMED || next == CANCELLED;
            case CONFIRMED -> next == PACKING || next == CANCELLED;
            case PACKING -> next == PACKED || next == CANCELLED;
            case PACKED -> next == OUT_FOR_DELIVERY || next == CANCELLED;
            case OUT_FOR_DELIVERY -> next == DELIVERED;
            case DELIVERED, CANCELLED -> false;
        };
    }
}
