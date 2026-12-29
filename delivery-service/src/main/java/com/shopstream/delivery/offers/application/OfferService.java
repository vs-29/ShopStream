package com.shopstream.delivery.offers.application;

import com.shopstream.delivery.deliveries.application.DeliveryService;
import com.shopstream.delivery.deliveries.domain.Delivery;
import com.shopstream.delivery.offers.domain.Offer;
import com.shopstream.delivery.offers.domain.OfferStatus;
import com.shopstream.delivery.offers.infrastructure.OfferRepository;
import com.shopstream.delivery.riders.application.RiderChanged;
import com.shopstream.delivery.riders.application.RiderService;
import com.shopstream.delivery.riders.domain.Rider;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Finds a rider for every order: asks one free rider, waits 15 seconds, then asks the next one.
 * Both queues are in PostgreSQL (waiting orders by created_at, free riders by free_since) and not in a Java
 * PriorityQueue, so they survive a restart. OfferJobs calls closeExpired and offerWaiting every second.
 */
@Service
public class OfferService {

    static final Duration TIME_TO_ANSWER = Duration.ofSeconds(15);

    // A rider who said no, or did not answer, may be asked about the same order again after this time.
    static final Duration ASK_AGAIN_AFTER = Duration.ofMinutes(1);

    private static final Logger log = LoggerFactory.getLogger(OfferService.class);

    private final OfferRepository offers;
    private final DeliveryService deliveries;
    private final RiderService riders;
    private final RiderChooser chooser;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public OfferService(OfferRepository offers, DeliveryService deliveries, RiderService riders, RiderChooser chooser,
                        ApplicationEventPublisher events, Clock clock) {
        this.offers = offers;
        this.deliveries = deliveries;
        this.riders = riders;
        this.chooser = chooser;
        this.events = events;
        this.clock = clock;
    }

    /** Matches waiting orders, oldest first, with free riders. */
    @Transactional
    public void offerWaiting() {
        if (!offers.tryQueueLock()) {
            return; // another copy of this service is doing it
        }
        List<Delivery> waiting = deliveries.withoutRiderOrOffer();
        if (waiting.isEmpty()) {
            return;
        }
        List<Rider> free = new ArrayList<>(riders.freeWithoutOffer());
        Instant now = clock.instant();

        for (Delivery delivery : waiting) {
            if (free.isEmpty()) {
                return;
            }
            Set<UUID> askedAlready = offers.findRidersAskedSince(delivery.getOrderId(), now.minus(ASK_AGAIN_AFTER));
            List<Rider> candidates = free.stream().filter(r -> !askedAlready.contains(r.getId())).toList();
            if (candidates.isEmpty()) {
                continue; // everyone said no to this order, but they may want the next one
            }
            Rider rider = chooser.choose(candidates, delivery);
            free.remove(rider);
            offers.save(new Offer(delivery.getOrderId(), rider.getId(), now, now.plus(TIME_TO_ANSWER)));
            events.publishEvent(new RiderChanged(rider.getId()));
            log.info("Order {} is offered to rider {}", delivery.getOrderId(), rider.getId());
        }
    }

    /** Closes the offers that nobody answered in time. */
    @Transactional
    public void closeExpired() {
        Instant now = clock.instant();
        for (UUID id : offers.findExpired(now)) {
            if (offers.expire(id, now) == 1) { // 0: the rider answered in this very moment
                Offer offer = offers.findById(id).orElseThrow();
                log.info("Rider {} did not answer about order {}", offer.getRiderId(), offer.getOrderId());
                riders.backOfTheQueue(offer.getRiderId());
            }
        }
    }

    @Transactional
    public void accept(UUID offerId, UUID riderId) {
        if (offers.accept(offerId, riderId, clock.instant()) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This offer has expired");
        }
        // If the next line fails, the whole transaction is undone, and the offer is open again.
        deliveries.giveTo(offers.findById(offerId).orElseThrow().getOrderId(), riderId);
    }

    @Transactional
    public void reject(UUID offerId, UUID riderId) {
        if (offers.reject(offerId, riderId) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This offer has expired");
        }
        riders.backOfTheQueue(riderId);
    }

    /** The order this rider is asked about right now. */
    @Transactional(readOnly = true)
    public Optional<OpenOffer> openOfferOf(UUID riderId) {
        Instant now = clock.instant();
        return offers.findByRiderIdAndStatusAndExpiresAtAfter(riderId, OfferStatus.OFFERED, now)
                .map(offer -> {
                    Delivery delivery = deliveries.get(offer.getOrderId());
                    return new OpenOffer(offer.getId(), delivery.getOrderNumber(), delivery.getItemCount(),
                            delivery.getDropAddress(), Duration.between(now, offer.getExpiresAt()).toMillis());
                });
    }

    /** For admins: every order without a rider, and how the search is going. */
    @Transactional(readOnly = true)
    public List<WaitingOrder> waitingOrders() {
        List<UUID> orderIds = deliveries.withoutRider().stream().map(Delivery::getOrderId).toList();
        Map<UUID, List<Offer>> byOrder = offers.findByOrderIdIn(orderIds).stream()
                .collect(Collectors.groupingBy(Offer::getOrderId));
        return orderIds.stream().map(id -> waitingOrder(id, byOrder.getOrDefault(id, List.of()))).toList();
    }

    private WaitingOrder waitingOrder(UUID orderId, List<Offer> asked) {
        String name = asked.stream()
                .filter(o -> o.getStatus() == OfferStatus.OFFERED)
                .findFirst()
                .map(o -> riders.get(o.getRiderId()).getName())
                .orElse(null);
        return new WaitingOrder(orderId, name, name == null && !asked.isEmpty());
    }

    /**
     * The customer's name and phone are missing on purpose: a rider gets them only after accepting.
     * The time left is a duration, because the clock on the rider's phone may be wrong.
     */
    public record OpenOffer(UUID id, Long orderNumber, int itemCount, String dropAddress, long millisLeft) {
    }

    /** askedRider: who is being asked now, or empty. nobodyAccepted: riders were asked, but none of them said yes. */
    public record WaitingOrder(UUID orderId, String askedRider, boolean nobodyAccepted) {
    }
}
