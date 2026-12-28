package com.shopstream.order.ordering.application;

import com.shopstream.events.OrderPlaced;
import com.shopstream.order.messaging.OutboxWriter;
import com.shopstream.order.ordering.domain.IdempotencyKey;
import com.shopstream.order.ordering.domain.Order;
import com.shopstream.order.ordering.domain.OrderItem;
import com.shopstream.order.ordering.infrastructure.IdempotencyKeyRepository;
import com.shopstream.order.ordering.infrastructure.OrderRepository;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class OrderService {

    // Release 1 has one store, the one Inventory seeds
    private static final Long MAIN_STORE = 1L;

    private final OrderRepository orders;
    private final IdempotencyKeyRepository keys;
    private final RequestHasher hasher;
    private final OutboxWriter outbox;
    private final Clock clock;

    public OrderService(OrderRepository orders, IdempotencyKeyRepository keys, RequestHasher hasher,
                        OutboxWriter outbox, Clock clock) {
        this.orders = orders;
        this.keys = keys;
        this.hasher = hasher;
        this.outbox = outbox;
        this.clock = clock;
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

        return order;
    }

    private OrderPlaced toEvent(Order order) {
        List<OrderPlaced.Line> lines = order.getItems().stream()
                .map(i -> new OrderPlaced.Line(i.getProductId(), i.getQuantity(), i.getUnitPrice()))
                .toList();
        return new OrderPlaced(order.getId(), order.getCustomerId(), order.getStoreId(), lines, order.getTotal());
    }

    @Transactional(readOnly = true)
    public List<Order> mine(UUID customerId) {
        return orders.findByCustomerIdOrderByCreatedAtDesc(customerId);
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
