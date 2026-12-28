package com.shopstream.order.ordering.api;

import com.shopstream.order.ordering.domain.CancelReason;
import com.shopstream.order.ordering.domain.Order;
import com.shopstream.order.ordering.domain.OrderStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What the browser gets to see of an order. version goes up with every change, so the page can spot old news. */
public record OrderResponse(UUID id, Long orderNumber, OrderStatus status, CancelReason cancelReason,
                            String deliveryAddress, String riderName, String riderPhone,
                            List<ItemResponse> items, long total, Instant createdAt, Long version) {

    public record ItemResponse(UUID productId, String name, int quantity, long unitPrice) {
    }

    static OrderResponse of(Order o) {
        List<ItemResponse> items = o.getItems().stream()
                .map(i -> new ItemResponse(i.getProductId(), i.getName(), i.getQuantity(), i.getUnitPrice()))
                .toList();
        return new OrderResponse(o.getId(), o.getOrderNumber(), o.getStatus(), o.getCancelReason(),
                o.getDeliveryAddress(), o.getRiderName(), o.getRiderPhone(), items,
                o.getTotal(), o.getCreatedAt(), o.getVersion());
    }
}
