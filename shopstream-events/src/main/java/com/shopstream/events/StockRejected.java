package com.shopstream.events;

import java.util.UUID;

/**
 * Inventory set nothing aside. productId is the first item with a problem.
 * currentPrice is empty when Inventory does not sell that product.
 */
public record StockRejected(UUID orderId, Reason reason, UUID productId, int requested, int available,
                            Long currentPrice) {

    public static final String TYPE = "StockRejected";

    public enum Reason {
        OUT_OF_STOCK,
        PRICE_CHANGED
    }
}
