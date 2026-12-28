package com.shopstream.events;

import java.util.UUID;

/** The order is not paid. */
public record PaymentFailed(UUID orderId, Reason reason) {

    public static final String TYPE = "PaymentFailed";

    public enum Reason {
        /** The gateway answered "no". */
        DECLINED,
        /** The gateway was down or too slow, so we never got an answer. */
        GATEWAY_UNAVAILABLE
    }
}
