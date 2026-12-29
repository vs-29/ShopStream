package com.shopstream.delivery.offers.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Looks at the queues every second. The 15 seconds are not counted here: they are a time in the database, so a
 * restart does not lose them. Tests switch this timer off and call the service themselves.
 */
@Component
@ConditionalOnProperty(name = "shopstream.offers.jobs", havingValue = "true", matchIfMissing = true)
public class OfferJobs {

    private static final Logger log = LoggerFactory.getLogger(OfferJobs.class);

    private final OfferService offers;

    public OfferJobs(OfferService offers) {
        this.offers = offers;
    }

    @Scheduled(fixedDelay = 1000)
    public void run() {
        try {
            offers.closeExpired();
            offers.offerWaiting();
        } catch (OptimisticLockingFailureException e) {
            log.info("A rider changed in the same moment, trying again in a second");
        }
    }
}
