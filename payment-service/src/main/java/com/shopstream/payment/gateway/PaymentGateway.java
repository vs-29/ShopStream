package com.shopstream.payment.gateway;

import java.util.UUID;

/** The outside company that takes the money. We only have a simulated one, but a real one would fit here too. */
public interface PaymentGateway {

    /**
     * Takes the money. paymentKey is the gateway's guard against charging twice:
     * the same key again gives the first answer again, and takes no more money.
     */
    ChargeResult charge(UUID paymentKey, long amount);

    /** Gives the money back if it was taken. If it was not, this key can never be charged any more. */
    void cancel(UUID paymentKey);

    /** The gateway's answer. reference is its own number for the payment. */
    record ChargeResult(boolean approved, String reference) {
    }
}
