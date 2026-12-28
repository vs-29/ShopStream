package com.shopstream.events;

import java.util.UUID;

/** The gateway took the money. amount is in paise. */
public record PaymentCompleted(UUID orderId, UUID paymentId, long amount) {

    public static final String TYPE = "PaymentCompleted";
}
