package com.shopstream.payment.gateway;

/** The gateway is down or too slow. We do not know whether it took the money. */
public class GatewayException extends RuntimeException {

    public GatewayException(String message) {
        super(message);
    }

    public GatewayException(String message, Throwable cause) {
        super(message, cause);
    }
}
