package com.shopstream.payment.payments.application;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** The timer for VoidService. Tests switch it off and call the service themselves. */
@Component
@ConditionalOnProperty(name = "shopstream.payments.jobs", havingValue = "true", matchIfMissing = true)
public class VoidJob {

    private final VoidService voids;

    public VoidJob(VoidService voids) {
        this.voids = voids;
    }

    @Scheduled(fixedDelay = 10_000)
    public void run() {
        voids.cancelUnclearPayments();
    }
}
