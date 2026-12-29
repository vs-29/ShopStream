package com.shopstream.delivery.offers.domain;

public enum OfferStatus {
    /** The rider is being asked right now. Every other status is final. */
    OFFERED,
    ACCEPTED,
    /** The rider said no, or went offline. */
    REJECTED,
    /** The rider did not answer in time. */
    EXPIRED
}
