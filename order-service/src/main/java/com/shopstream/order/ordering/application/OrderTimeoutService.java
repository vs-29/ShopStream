package com.shopstream.order.ordering.application;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;

/** Ends orders that waited too long, for example because the Payment service is down. */
@Service
public class OrderTimeoutService {

    private static final Logger log = LoggerFactory.getLogger(OrderTimeoutService.class);

    private final OrderService orders;

    public OrderTimeoutService(OrderService orders) {
        this.orders = orders;
    }

    /** No @Transactional here: each order is its own small transaction, so one that fails does not undo the others. */
    public void cancelLateOrders() {
        for (UUID orderId : orders.findTooLate()) {
            try {
                orders.cancelIfTooLate(orderId);
            } catch (OptimisticLockingFailureException e) {
                log.info("Order {} got its answer in this very moment, so we leave it alone", orderId);
            }
        }
    }
}
