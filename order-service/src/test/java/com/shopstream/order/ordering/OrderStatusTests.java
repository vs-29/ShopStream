package com.shopstream.order.ordering;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.shopstream.order.ordering.domain.Order;
import com.shopstream.order.ordering.domain.OrderItem;
import com.shopstream.order.ordering.domain.OrderStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OrderStatusTests {

    private final Order order = new Order(1001L, UUID.randomUUID(), 1L, "MG Road, Pune",
            List.of(new OrderItem(UUID.randomUUID(), "Milk", 2, 3000)), Instant.now());

    @Test
    void anOrderWalksThroughEveryStep() {
        order.moveTo(OrderStatus.CONFIRMED);
        order.moveTo(OrderStatus.PACKING);
        order.moveTo(OrderStatus.PACKED);
        order.moveTo(OrderStatus.OUT_FOR_DELIVERY);
        order.moveTo(OrderStatus.DELIVERED);
        assertEquals(OrderStatus.DELIVERED, order.getStatus());
    }

    @Test
    void anOrderCannotSkipAStep() {
        assertThrows(IllegalStateException.class, () -> order.moveTo(OrderStatus.PACKED));
        assertEquals(OrderStatus.PLACED, order.getStatus());
    }

    @Test
    void anOrderOnItsWayCannotBeCancelled() {
        assertFalse(OrderStatus.OUT_FOR_DELIVERY.canMoveTo(OrderStatus.CANCELLED));
    }
}
