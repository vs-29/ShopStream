package com.shopstream.payment.payments.api;

import com.shopstream.payment.payments.domain.PaymentStatus;
import com.shopstream.payment.payments.infrastructure.PaymentRepository;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Lets an admin look up the payment of an order. SecurityConfig keeps everyone else out. */
@RestController
public class PaymentController {

    private final PaymentRepository payments;

    public PaymentController(PaymentRepository payments) {
        this.payments = payments;
    }

    @GetMapping("/api/payments/{orderId}")
    public PaymentResponse get(@PathVariable UUID orderId) {
        return payments.findByOrderId(orderId)
                .map(p -> new PaymentResponse(p.getId(), p.getOrderId(), p.getAmount(), p.getStatus(),
                        p.getGatewayRef(), p.getCreatedAt()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No payment for this order"));
    }

    public record PaymentResponse(UUID id, UUID orderId, long amount, PaymentStatus status, String gatewayRef,
                                  Instant createdAt) {
    }
}
