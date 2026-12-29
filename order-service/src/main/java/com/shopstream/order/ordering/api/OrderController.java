package com.shopstream.order.ordering.api;

import com.shopstream.order.ordering.application.NewOrder;
import com.shopstream.order.ordering.application.OrderService;
import com.shopstream.order.ordering.domain.Order;
import jakarta.validation.Valid;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
public class OrderController {

    private final OrderService orderService;
    private final LiveOrders liveOrders;
    private final Clock clock;

    public OrderController(OrderService orderService, LiveOrders liveOrders, Clock clock) {
        this.orderService = orderService;
        this.liveOrders = liveOrders;
        this.clock = clock;
    }

    // The customer id comes from the token, never from the request body, so nobody can order as someone else.
    @PostMapping("/api/orders")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public OrderResponse place(@AuthenticationPrincipal Jwt token,
                               @RequestHeader("Idempotency-Key") String requestKey,
                               @Valid @RequestBody NewOrder request) {
        if (requestKey.isBlank() || requestKey.length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Idempotency-Key must be 1 to 100 characters");
        }
        return OrderResponse.forCustomer(orderService.place(userId(token), requestKey, request));
    }

    @GetMapping("/api/orders/mine")
    public List<OrderResponse> mine(@AuthenticationPrincipal Jwt token) {
        return orderService.mine(userId(token)).stream().map(OrderResponse::forCustomer).toList();
    }

    // Only admins get here, see SecurityConfig.
    @GetMapping("/api/orders")
    public List<OrderResponse> newest() {
        return orderService.newest().stream().map(OrderResponse::forAdmin).toList();
    }

    /** This answer never ends: the line stays open, and every change to an order is one more message on it. */
    @GetMapping(path = "/api/orders/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@AuthenticationPrincipal Jwt token) {
        Duration tokenLeft = Duration.between(clock.instant(), token.getExpiresAt());
        return liveOrders.open(userId(token), isAdmin(token), tokenLeft);
    }

    @GetMapping("/api/orders/{id}")
    public OrderResponse get(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        Order order = orderService.get(id, userId(token), isAdmin(token));
        return isAdmin(token) ? OrderResponse.forAdmin(order) : OrderResponse.forCustomer(order);
    }

    // Only admins get here too: SecurityConfig lets nobody else send a POST to an order.
    @PostMapping("/api/orders/{id}/packing")
    public OrderResponse startPacking(@PathVariable UUID id) {
        return OrderResponse.forAdmin(orderService.startPacking(id));
    }

    @PostMapping("/api/orders/{id}/packed")
    public OrderResponse markPacked(@PathVariable UUID id) {
        return OrderResponse.forAdmin(orderService.markPacked(id));
    }

    private boolean isAdmin(Jwt token) {
        return "ADMIN".equals(token.getClaimAsString("role"));
    }

    private UUID userId(Jwt token) {
        return UUID.fromString(token.getSubject());
    }
}
