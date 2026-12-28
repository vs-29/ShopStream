package com.shopstream.events;

/** Kafka topic names, in one place so the sender and the receiver can never spell them differently. */
public final class Topics {

    public static final String ORDER_EVENTS = "order.events";
    public static final String ORDER_EVENTS_DLT = "order.events.DLT";

    public static final String INVENTORY_EVENTS = "inventory.events";
    public static final String INVENTORY_EVENTS_DLT = "inventory.events.DLT";

    public static final String PAYMENT_EVENTS = "payment.events";
    public static final String PAYMENT_EVENTS_DLT = "payment.events.DLT";

    public static final String DELIVERY_EVENTS = "delivery.events";
    public static final String DELIVERY_EVENTS_DLT = "delivery.events.DLT";

    /** Events with the same key always go to the same partition, so one order's events stay in order. */
    public static final int PARTITIONS = 3;

    private Topics() {
    }
}
