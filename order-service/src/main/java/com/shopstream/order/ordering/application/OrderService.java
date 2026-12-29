package com.shopstream.order.ordering.application;

import com.shopstream.events.DeliveryCompleted;
import com.shopstream.events.DeliveryPickedUp;
import com.shopstream.events.OrderCancelled;
import com.shopstream.events.OrderConfirmed;
import com.shopstream.events.OrderPacked;
import com.shopstream.events.OrderPlaced;
import com.shopstream.events.PaymentCompleted;
import com.shopstream.events.PaymentFailed;
import com.shopstream.events.RiderAssigned;
import com.shopstream.events.StockRejected;
import com.shopstream.order.messaging.OutboxWriter;
import com.shopstream.order.ordering.domain.CancelReason;
import com.shopstream.order.ordering.domain.IdempotencyKey;
import com.shopstream.order.ordering.domain.Order;
import com.shopstream.order.ordering.domain.OrderItem;
import com.shopstream.order.ordering.domain.OrderStatus;
import com.shopstream.order.ordering.infrastructure.IdempotencyKeyRepository;
import com.shopstream.order.ordering.infrastructure.OrderRepository;
import com.shopstream.order.user.domain.User;
import com.shopstream.order.user.infrastructure.UserRepository;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    // Release 1 has one store, the one Inventory seeds
    private static final Long MAIN_STORE = 1L;

    // SecureRandom and not Random: nobody can work out the next delivery code from the earlier ones
    private static final SecureRandom RANDOM = new SecureRandom();

    private final OrderRepository orders;
    private final UserRepository users;
    private final IdempotencyKeyRepository keys;
    private final RequestHasher hasher;
    private final PasswordEncoder hashes;
    private final OutboxWriter outbox;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final Duration timeLimit;

    public OrderService(OrderRepository orders, UserRepository users, IdempotencyKeyRepository keys,
                        RequestHasher hasher, PasswordEncoder hashes, OutboxWriter outbox,
                        ApplicationEventPublisher events, Clock clock,
                        @Value("${shopstream.orders.time-limit}") Duration timeLimit) {
        this.orders = orders;
        this.users = users;
        this.keys = keys;
        this.hasher = hasher;
        this.hashes = hashes;
        this.outbox = outbox;
        this.events = events;
        this.clock = clock;
        this.timeLimit = timeLimit;
    }

    @Transactional
    public Order place(UUID customerId, String requestKey, NewOrder request) {
        // part 1: has this customer already used this requestKey?
        //   - Make the request's fingerprint with hasher.hash(request).
        //   - Look in keys with findById(new IdempotencyKey.Key(customerId, requestKey)).
        //   - Found, same fingerprint: return the order it points to. Do not create a new one.
        //   - Found, different fingerprint: refuse with 422 (HttpStatus.UNPROCESSABLE_CONTENT).
        //   - Not found: carry on below.
        String hash = hasher.hash(request);
        var used = keys.findById(new IdempotencyKey.Key(customerId, requestKey));
        if (used.isPresent()) {
            if (!used.get().getRequestHash().equals(hash)) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                        "This key was used for a different order");
            }
            return orders.findById(used.get().getOrderId()).orElseThrow();
        }

        long differentProducts = request.lines().stream().map(NewOrder.Line::productId).distinct().count();
        if (differentProducts < request.lines().size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Each product can be in the order only once");
        }

        List<OrderItem> items = request.lines().stream()
                .map(line -> new OrderItem(line.productId(), line.name(), line.quantity(), line.unitPrice()))
                .toList();
        Order order = orders.save(new Order(orders.nextOrderNumber(), customerId, MAIN_STORE,
                request.deliveryAddress(), items, clock.instant()));

        //part 2: save a new IdempotencyKey that points to this order.
        //   Why here, inside the same @Transactional method, and not after it?
        keys.save(new IdempotencyKey(customerId, requestKey, hash,order.getId(), clock.instant()));

        // YOUR TURN, part 1: put an OrderPlaced event in the outbox.
        //   - Call outbox.add(eventType, aggregateId, payload).
        //   - The type is OrderPlaced.TYPE, the aggregateId is the order's id,
        //     and toEvent(order) below builds the payload.
        //   Why save it here, in the same transaction, and not send it to Kafka from here?
        outbox.add(OrderPlaced.TYPE, order.getId(), toEvent(order));

        // for the live orders page, see LiveOrders
        events.publishEvent(new OrderChanged(order));
        return order;
    }

    private OrderPlaced toEvent(Order order) {
        List<OrderPlaced.Line> lines = order.getItems().stream()
                .map(i -> new OrderPlaced.Line(i.getProductId(), i.getQuantity(), i.getUnitPrice()))
                .toList();
        return new OrderPlaced(order.getId(), order.getCustomerId(), order.getStoreId(), lines, order.getTotal(),
                payBefore(order));
    }

    /** The last moment the order may still be paid. After that, cancelIfTooLate ends it. */
    private Instant payBefore(Order order) {
        return order.getCreatedAt().plus(timeLimit);
    }

    /** Inventory could not reserve the stock, so the order ends here. Nothing was taken and nothing was paid. */
    @Transactional
    public void stockRejected(StockRejected event) {
        Order order = orders.findById(event.orderId()).orElseThrow();
        if (order.getStatus() != OrderStatus.PLACED) {
            log.info("Order {} is already {}, so the stock answer changes nothing", order.getId(), order.getStatus());
            return;
        }
        log.info("Stock rejected for order {}: {} for product {}", order.getId(), event.reason(), event.productId());
        cancel(order, CancelReason.valueOf(event.reason().name()), event.productId());
    }

    @Transactional
    public void paymentCompleted(PaymentCompleted event) {
        Order order = orders.findById(event.orderId()).orElseThrow();
        if (order.getStatus() != OrderStatus.PLACED) {
            // Usually the time limit was faster. Payment hears OrderCancelled too, and gives the money back.
            log.warn("Order {} is already {}, but payment {} arrived", order.getId(), order.getStatus(),
                    event.paymentId());
            return;
        }
        order.confirm(newOtp());
        events.publishEvent(new OrderChanged(order));
        outbox.add(OrderConfirmed.TYPE, order.getId(), confirmed(order));
        log.info("Order {} is paid and confirmed", order.getId());
    }

    /** 4 digits, from 0000 to 9999. */
    private String newOtp() {
        return String.format(Locale.ROOT, "%04d", RANDOM.nextInt(10_000));
    }

    /** Everything the Delivery service needs, so it never has to ask us. The code leaves this service only as a hash. */
    private OrderConfirmed confirmed(Order order) {
        User customer = users.findById(order.getCustomerId()).orElseThrow();
        int itemCount = order.getItems().stream().mapToInt(OrderItem::getQuantity).sum();
        return new OrderConfirmed(order.getId(), order.getOrderNumber(), order.getStoreId(), customer.getId(),
                order.getDeliveryAddress(), customer.getName(), customer.getPhone(), itemCount, 0,
                hashes.encode(order.getDeliveryOtp()));
    }

    /** An admin starts to collect the items. */
    @Transactional
    public Order startPacking(UUID orderId) {
        return adminMovesTo(OrderStatus.PACKING, orderId);
    }

    /** The bag is ready. The Delivery service hears it, and only then lets the rider pick it up. */
    @Transactional
    public Order markPacked(UUID orderId) {
        Order order = adminMovesTo(OrderStatus.PACKED, orderId);
        outbox.add(OrderPacked.TYPE, orderId, new OrderPacked(orderId, order.getStoreId()));
        return order;
    }

    private Order adminMovesTo(OrderStatus next, UUID orderId) {
        Order order = orders.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (!order.getStatus().canMoveTo(next)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "An order cannot go from " + order.getStatus() + " to " + next);
        }
        order.moveTo(next);
        events.publishEvent(new OrderChanged(order));
        return order;
    }

    /** Only fills in the rider. The status stays: a rider can be assigned before or after packing. */
    @Transactional
    public void riderAssigned(RiderAssigned event) {
        Order order = orders.findById(event.orderId()).orElseThrow();
        order.setRider(event.riderId(), event.riderName(), event.riderPhone());
        events.publishEvent(new OrderChanged(order));
        log.info("Order {} has a rider", order.getId());
    }

    @Transactional
    public void pickedUp(DeliveryPickedUp event) {
        riderMovesTo(OrderStatus.OUT_FOR_DELIVERY, event.orderId());
    }

    @Transactional
    public void delivered(DeliveryCompleted event) {
        riderMovesTo(OrderStatus.DELIVERED, event.orderId());
    }

    /** Delivery only tells us what happened. Whether the status changes is decided here, see ADR 015. */
    private void riderMovesTo(OrderStatus next, UUID orderId) {
        Order order = orders.findById(orderId).orElseThrow();
        if (!order.getStatus().canMoveTo(next)) {
            log.warn("Order {} is {}, so it cannot become {}", orderId, order.getStatus(), next);
            return;
        }
        order.moveTo(next);
        events.publishEvent(new OrderChanged(order));
        log.info("Order {} is now {}", orderId, next);
    }

    @Transactional
    public void paymentFailed(PaymentFailed event) {
        Order order = orders.findById(event.orderId()).orElseThrow();
        if (order.getStatus() != OrderStatus.PLACED) {
            log.info("Order {} is already {}, so the failed payment changes nothing", order.getId(),
                    order.getStatus());
            return;
        }
        log.info("Payment failed for order {}: {}", order.getId(), event.reason());
        cancel(order, CancelReason.PAYMENT_FAILED, null);
    }

    /** The orders that waited longer than the time limit, at most 100 at once. */
    @Transactional(readOnly = true)
    public List<UUID> findTooLate() {
        return orders.findStillPlaced(clock.instant().minus(timeLimit), Limit.of(100));
    }

    /**
     * Cancels one order that waited too long. The payment can arrive in the same moment. Then both want to change
     * the order, and its version number lets only the first one save.
     */
    @Transactional
    public void cancelIfTooLate(UUID orderId) {
        Order order = orders.findById(orderId).orElseThrow();
        if (order.getStatus() != OrderStatus.PLACED || !clock.instant().isAfter(payBefore(order))) {
            return; // an answer came after we made the list
        }
        log.warn("Order {} was not paid within {} seconds, cancelling it", orderId, timeLimit.toSeconds());
        cancel(order, CancelReason.TIMEOUT, null);
    }

    /**
     * Cancels the order and tells the other services, in one transaction. Inventory then puts the stock back,
     * and Payment gives the money back if it took any.
     */
    private void cancel(Order order, CancelReason reason, UUID productId) {
        String previousStatus = order.getStatus().name();
        order.cancel(reason, productId);
        events.publishEvent(new OrderChanged(order));
        outbox.add(OrderCancelled.TYPE, order.getId(),
                new OrderCancelled(order.getId(), reason.name(), previousStatus, order.getTotal()));
    }

    @Transactional(readOnly = true)
    public List<Order> mine(UUID customerId) {
        return orders.findByCustomerIdOrderByCreatedAtDesc(customerId);
    }

    /** For admins: the 50 newest orders of all customers. */
    @Transactional(readOnly = true)
    public List<Order> newest() {
        return orders.findByIdInOrderByCreatedAtDesc(orders.findNewestIds(Limit.of(50)));
    }

    /** A customer may open only their own order. An admin may open any order. */
    @Transactional(readOnly = true)
    public Order get(UUID orderId, UUID userId, boolean admin) {
        Order order = orders.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (!admin && !order.getCustomerId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This is not your order");
        }
        return order;
    }
}
