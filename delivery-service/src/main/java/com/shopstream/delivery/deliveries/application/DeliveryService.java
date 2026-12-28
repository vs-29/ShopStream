package com.shopstream.delivery.deliveries.application;

import com.shopstream.delivery.deliveries.domain.Delivery;
import com.shopstream.delivery.deliveries.domain.DeliveryStatus;
import com.shopstream.delivery.deliveries.infrastructure.DeliveryRepository;
import com.shopstream.delivery.messaging.OutboxWriter;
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
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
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
    private final OutboxWriter outbox;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public DeliveryService(DeliveryRepository deliveries, RiderService riders, OutboxWriter outbox,
                           ApplicationEventPublisher events, Clock clock) {
        this.deliveries = deliveries;
        this.riders = riders;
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
        deliveries.save(new Delivery(order, clock.instant()));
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

    /** An admin picks a rider for an order. Returns the rider, so the page can show the name at once. */
    @Transactional
    public Rider assign(UUID orderId, UUID riderId) {
        Delivery delivery = find(orderId);
        Rider rider = riders.get(riderId);

        if (rider.getStatus() != RiderStatus.AVAILABLE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This rider is not free");
        }
        check(delivery, DeliveryStatus.ASSIGNED);

        delivery.assignTo(riderId);
        rider.setStatus(RiderStatus.ON_DELIVERY);
        outbox.add(RiderAssigned.TYPE, orderId,
                new RiderAssigned(orderId, riderId, rider.getName(), rider.getPhone()));
        events.publishEvent(new RiderChanged(riderId));
        return rider;
    }

    /** The order this rider is busy with. After it is delivered, the rider can no longer see the customer. */
    @Transactional(readOnly = true)
    public Optional<Delivery> current(UUID riderId) {
        return deliveries.findFirstByRiderIdAndStatusInOrderByCreatedAt(riderId, IN_PROGRESS);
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

    @Transactional
    public void deliver(UUID orderId, UUID riderId) {
        Delivery delivery = findOwn(orderId, riderId);
        check(delivery, DeliveryStatus.DELIVERED);

        delivery.moveTo(DeliveryStatus.DELIVERED);
        riders.get(riderId).setStatus(RiderStatus.AVAILABLE); // free for the next order
        outbox.add(DeliveryCompleted.TYPE, orderId, new DeliveryCompleted(orderId, riderId, clock.instant()));
        events.publishEvent(new RiderChanged(riderId));
    }

    /** Refuses a step that is not allowed with a clear 409, for example a second tap on the same button. */
    private void check(Delivery delivery, DeliveryStatus next) {
        if (!delivery.getStatus().canMoveTo(next)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A delivery cannot go from " + delivery.getStatus() + " to " + next);
        }
    }

    private Delivery find(UUID orderId) {
        return deliveries.findByOrderId(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Delivery does not know this order. Orders confirmed before this service existed stay unknown"));
    }

    private Delivery findOwn(UUID orderId, UUID riderId) {
        Delivery delivery = find(orderId);
        if (!riderId.equals(delivery.getRiderId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This is not your delivery");
        }
        return delivery;
    }
}
