package com.shopstream.events;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A customer placed an order. Inventory uses this to reserve the stock. Money is in paise.
 * payBefore: after this moment the order is cancelled, so nobody may charge it any more.
 */
public record OrderPlaced(UUID orderId, UUID customerId, Long storeId, List<Line> lines, long totalAmount,
                          Instant payBefore) {

    public static final String TYPE = "OrderPlaced";

    public record Line(UUID productId, int qty, long unitPrice) {
    }
}
