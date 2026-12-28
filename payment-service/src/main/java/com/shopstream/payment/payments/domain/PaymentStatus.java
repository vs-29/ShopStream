package com.shopstream.payment.payments.domain;

public enum PaymentStatus {
    /** We have the money. */
    CAPTURED,
    /** The gateway said no. Nothing was taken. */
    FAILED,
    /** We never got an answer, so we must still tell the gateway to cancel. */
    VOIDING,
    /** The gateway confirmed the cancel. If it had taken money, it gave it back. */
    VOIDED
}
