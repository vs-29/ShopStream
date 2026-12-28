package com.shopstream.events;

import java.util.List;
import java.util.UUID;

/** A customer placed an order. Inventory uses this to reserve the stock (P4). Money is in paise. */
public record OrderPlaced(UUID orderId, UUID customerId, Long storeId, List<Line> lines, long totalAmount) {

    public static final String TYPE = "OrderPlaced";

    public record Line(UUID productId, int qty, long unitPrice) {
    }
}
