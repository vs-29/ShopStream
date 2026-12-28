package com.shopstream.order.ordering.api;

import com.shopstream.order.ordering.application.NewOrder;
import com.shopstream.order.ordering.application.OrderService;
import com.shopstream.order.ordering.domain.CancelReason;
import com.shopstream.order.ordering.domain.Order;
import com.shopstream.order.ordering.domain.OrderStatus;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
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

@RestController
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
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
        return toResponse(orderService.place(userId(token), requestKey, request));
    }

    @GetMapping("/api/orders/mine")
    public List<OrderResponse> mine(@AuthenticationPrincipal Jwt token) {
        return orderService.mine(userId(token)).stream().map(this::toResponse).toList();
    }

    @GetMapping("/api/orders/{id}")
    public OrderResponse get(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        boolean admin = "ADMIN".equals(token.getClaimAsString("role"));
        return toResponse(orderService.get(id, userId(token), admin));
    }

    private UUID userId(Jwt token) {
        return UUID.fromString(token.getSubject());
    }

    private OrderResponse toResponse(Order o) {
        List<ItemResponse> items = o.getItems().stream()
                .map(i -> new ItemResponse(i.getProductId(), i.getName(), i.getQuantity(), i.getUnitPrice()))
                .toList();
        return new OrderResponse(o.getId(), o.getOrderNumber(), o.getStatus(), o.getCancelReason(),
                o.getDeliveryAddress(), items, o.getTotal(), o.getCreatedAt());
    }

    public record OrderResponse(UUID id, Long orderNumber, OrderStatus status, CancelReason cancelReason,
                                String deliveryAddress, List<ItemResponse> items, long total, Instant createdAt) {
    }

    public record ItemResponse(UUID productId, String name, int quantity, long unitPrice) {
    }
}
