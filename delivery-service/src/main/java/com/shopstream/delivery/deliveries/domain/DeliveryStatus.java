package com.shopstream.delivery.deliveries.domain;

/** The steps of a delivery, and which step may follow which. OrderStatus in the Order service works the same way. */
public enum DeliveryStatus {
    UNASSIGNED,
    ASSIGNED,
    PICKED_UP,
    DELIVERED;

    public boolean canMoveTo(DeliveryStatus next) {
        return switch (this) {
            case UNASSIGNED -> next == ASSIGNED;
            case ASSIGNED -> next == PICKED_UP;
            case PICKED_UP -> next == DELIVERED;
            case DELIVERED -> false;
        };
    }
}
