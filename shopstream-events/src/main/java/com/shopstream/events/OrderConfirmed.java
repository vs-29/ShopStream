package com.shopstream.events;

import java.util.UUID;

/**
 * The order is paid. Delivery uses this to plan the delivery, so it carries everything a rider needs
 * and Delivery never has to ask Order. amountToCollect is in paise, and 0 because every order is paid up front.
 * otpHash is the scrambled delivery code: Delivery can check a code with it, but cannot read the code from it.
 */
public record OrderConfirmed(UUID orderId, Long orderNumber, Long storeId, UUID customerId, String dropAddress,
                             String customerName, String customerPhone, int itemCount, long amountToCollect,
                             String otpHash) {

    public static final String TYPE = "OrderConfirmed";
}
