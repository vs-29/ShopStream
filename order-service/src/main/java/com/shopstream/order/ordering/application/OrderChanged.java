package com.shopstream.order.ordering.application;

import com.shopstream.order.ordering.domain.Order;

/** A note inside this service: "this order is new, or its status changed". It never goes to Kafka. */
public record OrderChanged(Order order) {
}
