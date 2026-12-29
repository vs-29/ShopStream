package com.shopstream.order.ordering.application;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The timer for OrderTimeoutService. The 2 minutes are not counted here: they start at the order's own created_at in
 * the database, so a restart does not lose them. Tests switch this timer off and call the service themselves.
 */
@Component
@ConditionalOnProperty(name = "shopstream.orders.jobs", havingValue = "true", matchIfMissing = true)
public class OrderTimeoutJob {

    private final OrderTimeoutService timeouts;

    public OrderTimeoutJob(OrderTimeoutService timeouts) {
        this.timeouts = timeouts;
    }

    // The first run is a minute after the start. If this service was down, payments may be waiting in Kafka,
    // and we want to read those before we call an order too late.
    @Scheduled(initialDelay = 60_000, fixedDelay = 5_000)
    public void run() {
        timeouts.cancelLateOrders();
    }
}
