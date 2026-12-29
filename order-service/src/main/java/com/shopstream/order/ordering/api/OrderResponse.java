package com.shopstream.order.ordering.api;

import com.shopstream.order.ordering.domain.CancelReason;
import com.shopstream.order.ordering.domain.Order;
import com.shopstream.order.ordering.domain.OrderStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * What the browser gets to see of an order. version goes up with every change, so the page can spot old news.
 * cancelledProductId is the item that was out of stock or changed its price.
 * deliveryOtp is filled only for the customer, and only while the rider is on the way.
 */
public record OrderResponse(UUID id, Long orderNumber, OrderStatus status, CancelReason cancelReason,
                            UUID cancelledProductId, String deliveryAddress, String riderName, String riderPhone,
                            String deliveryOtp, List<ItemResponse> items, long total, Instant createdAt, Long version) {

    public record ItemResponse(UUID productId, String name, int quantity, long unitPrice) {
    }

    /** For the customer who placed this order. */
    static OrderResponse forCustomer(Order o) {
        return build(o, o.getStatus() == OrderStatus.OUT_FOR_DELIVERY ? o.getDeliveryOtp() : null);
    }

    /** For admins: without the delivery code. Only the customer can say it, so the rider really has to meet them. */
    static OrderResponse forAdmin(Order o) {
        return build(o, null);
    }

    private static OrderResponse build(Order o, String deliveryOtp) {
        List<ItemResponse> items = o.getItems().stream()
                .map(i -> new ItemResponse(i.getProductId(), i.getName(), i.getQuantity(), i.getUnitPrice()))
                .toList();
        return new OrderResponse(o.getId(), o.getOrderNumber(), o.getStatus(), o.getCancelReason(),
                o.getCancelledProductId(), o.getDeliveryAddress(), o.getRiderName(), o.getRiderPhone(), deliveryOtp,
                items, o.getTotal(), o.getCreatedAt(), o.getVersion());
    }
}
