package com.shopstream.payment.payments.domain;

public enum PaymentStatus {
    /** We have the money. */
    CAPTURED,
    /** The gateway said no. Nothing was taken. */
    FAILED,
    /** The order is cancelled, and the gateway has or may have the money. We must still tell it to cancel. */
    VOIDING,
    /** The gateway confirmed the cancel. If it had taken money, it gave it back. */
    VOIDED
}
