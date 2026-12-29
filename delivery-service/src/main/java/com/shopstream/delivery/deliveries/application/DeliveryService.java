package com.shopstream.delivery.deliveries.application;

import com.shopstream.delivery.deliveries.domain.Delivery;
import com.shopstream.delivery.deliveries.domain.DeliveryStatus;
import com.shopstream.delivery.deliveries.infrastructure.DeliveryRepository;
import com.shopstream.delivery.messaging.OutboxWriter;
import com.shopstream.delivery.offers.domain.OfferStatus;
import com.shopstream.delivery.offers.infrastructure.OfferRepository;
import com.shopstream.delivery.riders.application.RiderChanged;
import com.shopstream.delivery.riders.application.RiderService;
import com.shopstream.delivery.riders.domain.Rider;
import com.shopstream.delivery.riders.domain.RiderStatus;
import com.shopstream.events.DeliveryCompleted;
import com.shopstream.events.DeliveryPickedUp;
import com.shopstream.events.OrderConfirmed;
import com.shopstream.events.OrderPacked;
import com.shopstream.events.RiderAssigned;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * From "this order is paid" to "the customer has it". Each step goes out as an event through the outbox,
 * and the Order service decides what it means for the order's status.
 */
@Service
public class DeliveryService {

    private static final Logger log = LoggerFactory.getLogger(DeliveryService.class);
    private static final List<DeliveryStatus> IN_PROGRESS = List.of(DeliveryStatus.ASSIGNED, DeliveryStatus.PICKED_UP);

    private final DeliveryRepository deliveries;
    private final RiderService riders;
    private final OfferRepository offers;
    private final PasswordEncoder hashes;
    private final OutboxWriter outbox;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public DeliveryService(DeliveryRepository deliveries, RiderService riders, OfferRepository offers,
                           PasswordEncoder hashes, OutboxWriter outbox, ApplicationEventPublisher events, Clock clock) {
        this.deliveries = deliveries;
        this.riders = riders;
        this.offers = offers;
        this.hashes = hashes;
        this.outbox = outbox;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public void orderConfirmed(OrderConfirmed order) {
        if (deliveries.existsByOrderId(order.orderId())) {
            log.info("Order {} already has a delivery", order.orderId());
            return;
        }
        deliveries.save(new Delivery(order, clock.instant())); // OfferService finds it here within a second
        events.publishEvent(RiderChanged.onlyForAdmins());
        log.info("Order {} needs a rider", order.orderId());
    }

    @Transactional
    public void orderPacked(OrderPacked order) {
        Optional<Delivery> delivery = deliveries.findByOrderId(order.orderId());
        if (delivery.isEmpty()) {
            // an order that was confirmed before this service existed
            log.warn("Order {} is packed, but it has no delivery", order.orderId());
            return;
        }
        delivery.get().markReadyForPickup();
        if (delivery.get().getRiderId() != null) {
            events.publishEvent(new RiderChanged(delivery.get().getRiderId()));
        }
    }

    /**
     * An admin picks a rider by hand, for when no rider accepts. Returns the rider, so the page can show the name at
     * once. While a rider is being asked, that rider decides, so the admin has to wait for the answer.
     */
    @Transactional
    public Rider assign(UUID orderId, UUID riderId) {
        if (offers.existsByOrderIdAndStatus(orderId, OfferStatus.OFFERED)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A rider is being asked about this order right now");
        }
        if (offers.existsByRiderIdAndStatus(riderId, OfferStatus.OFFERED)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This rider is being asked about another order");
        }
        return giveTo(orderId, riderId);
    }

    /** From here on the order belongs to this rider: they accepted it, or an admin chose them. */
    @Transactional
    public Rider giveTo(UUID orderId, UUID riderId) {
        Delivery delivery = get(orderId);
        Rider rider = riders.get(riderId);

        if (rider.getStatus() != RiderStatus.AVAILABLE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This rider is not free");
        }
        check(delivery, DeliveryStatus.ASSIGNED);

        delivery.assignTo(riderId);
        rider.startDelivery();
        outbox.add(RiderAssigned.TYPE, orderId,
                new RiderAssigned(orderId, riderId, rider.getName(), rider.getPhone()));
        events.publishEvent(new RiderChanged(riderId));
        return rider;
    }

    @Transactional(readOnly = true)
    public List<Delivery> withoutRider() {
        return deliveries.findByStatusOrderByCreatedAt(DeliveryStatus.UNASSIGNED);
    }

    @Transactional(readOnly = true)
    public List<Delivery> withoutRiderOrOffer() {
        return deliveries.findWithoutRiderOrOffer();
    }

    /** The order this rider is busy with. After it is delivered, the rider can no longer see the customer. */
    @Transactional(readOnly = true)
    public Optional<Delivery> current(UUID riderId) {
        return deliveries.findFirstByRiderIdAndStatusInOrderByCreatedAt(riderId, IN_PROGRESS);
    }

    /** Rider id to order id, for every rider who typed 5 wrong codes and now needs an admin. */
    @Transactional(readOnly = true)
    public Map<UUID, UUID> lockedOrders() {
        return deliveries.findByStatus(DeliveryStatus.PICKED_UP).stream()
                .filter(Delivery::isOtpLocked)
                .collect(Collectors.toMap(Delivery::getRiderId, Delivery::getOrderId));
    }

    @Transactional
    public void pickUp(UUID orderId, UUID riderId) {
        Delivery delivery = findOwn(orderId, riderId);
        if (!delivery.isReadyForPickup()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The order is not packed yet");
        }
        check(delivery, DeliveryStatus.PICKED_UP);

        delivery.moveTo(DeliveryStatus.PICKED_UP);
        outbox.add(DeliveryPickedUp.TYPE, orderId, new DeliveryPickedUp(orderId, riderId, clock.instant()));
        events.publishEvent(new RiderChanged(riderId));
    }

    /**
     * The rider types the code that the customer tells them at the door.
     * An exception normally undoes everything in the transaction. Here that would also undo the count of wrong codes,
     * and a rider could guess forever. noRollbackFor keeps the count.
     */
    @Transactional(noRollbackFor = WrongOtpException.class)
    public void deliver(UUID orderId, UUID riderId, String otp) {
        Delivery delivery = findOwn(orderId, riderId);
        check(delivery, DeliveryStatus.DELIVERED);
        if (delivery.needsOtp()) {
            checkOtp(delivery, otp);
        }

        delivery.complete();
        riders.get(riderId).becomeFree(clock.instant()); // back in the queue, at the end
        outbox.add(DeliveryCompleted.TYPE, orderId, new DeliveryCompleted(orderId, riderId, clock.instant()));
        events.publishEvent(new RiderChanged(riderId));
    }

    private void checkOtp(Delivery delivery, String otp) {
        if (otp == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ask the customer for the delivery code");
        }
        if (delivery.isOtpLocked()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Too many wrong codes. Ask the store to unlock it");
        }
        // We cannot turn the hash back into the code. matches() scrambles what the rider typed in the same way,
        // and looks whether the two results are equal.
        if (!hashes.matches(otp, delivery.getOtpHash())) {
            delivery.countWrongOtp();
            events.publishEvent(new RiderChanged(delivery.getRiderId())); // after the last try, admins see the lock
            throw new WrongOtpException(delivery.otpTriesLeft());
        }
    }

    /** After 5 wrong codes, an admin talks to the rider and the customer, and then gives 5 new tries. */
    @Transactional
    public void unlock(UUID orderId) {
        Delivery delivery = get(orderId);
        if (!delivery.isOtpLocked()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This delivery is not locked");
        }
        delivery.unlockOtp();
        events.publishEvent(new RiderChanged(delivery.getRiderId()));
        log.info("Order {} is unlocked, the rider may try the code again", orderId);
    }

    /** Refuses a step that is not allowed with a clear 409, for example a second tap on the same button. */
    private void check(Delivery delivery, DeliveryStatus next) {
        if (!delivery.getStatus().canMoveTo(next)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A delivery cannot go from " + delivery.getStatus() + " to " + next);
        }
    }

    @Transactional(readOnly = true)
    public Delivery get(UUID orderId) {
        return deliveries.findByOrderId(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Delivery does not know this order. Orders confirmed before this service existed stay unknown"));
    }

    private Delivery findOwn(UUID orderId, UUID riderId) {
        Delivery delivery = get(orderId);
        if (!riderId.equals(delivery.getRiderId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This is not your delivery");
        }
        return delivery;
    }
}
