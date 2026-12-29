package com.shopstream.delivery.deliveries.application;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Its own class, so DeliveryService.deliver can say: refuse the rider, but still save that this try was wrong. */
public class WrongOtpException extends ResponseStatusException {

    public WrongOtpException(int triesLeft) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, "Wrong code. Tries left: " + triesLeft);
    }
}
