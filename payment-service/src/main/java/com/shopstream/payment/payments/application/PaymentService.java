package com.shopstream.payment.payments.application;

import com.shopstream.events.PaymentCompleted;
import com.shopstream.events.PaymentFailed;
import com.shopstream.events.StockReserved;
import com.shopstream.payment.gateway.GatewayClient;
import com.shopstream.payment.gateway.GatewayException;
import com.shopstream.payment.gateway.PaymentGateway.ChargeResult;
import com.shopstream.payment.messaging.OutboxWriter;
import com.shopstream.payment.payments.domain.Payment;
import com.shopstream.payment.payments.domain.PaymentStatus;
import com.shopstream.payment.payments.infrastructure.PaymentRepository;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import java.time.Clock;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Takes the money for an order, once. The answer goes out through the outbox. */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final PaymentRepository payments;
    private final GatewayClient gateway;
    private final OutboxWriter outbox;
    private final Clock clock;

    public PaymentService(PaymentRepository payments, GatewayClient gateway, OutboxWriter outbox, Clock clock) {
        this.payments = payments;
        this.gateway = gateway;
        this.outbox = outbox;
        this.clock = clock;
    }

    /** MANDATORY: runs inside the listener's transaction, so the payment and "event handled" are saved together. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void pay(StockReserved order) {

        // ---- P5, YOUR TURN, part 1: never charge one order twice ----

         if (payments.existsByOrderId(order.orderId())) {
             log.info("Order {} already has a payment, so we do not charge it again", order.orderId());
             return;
         }

        // b) This key is new every time, so after a crash the gateway would charge again. Replace UUID.randomUUID().
        UUID paymentKey = order.orderId();

        try {
            ChargeResult answer = gateway.charge(paymentKey, order.totalAmount());
            if (answer.approved()) {
                completed(order, answer);
            } else {
                failed(order, PaymentStatus.FAILED, answer.reference(), PaymentFailed.Reason.DECLINED);
            }
        } catch (GatewayException | CallNotPermittedException e) {
            // Three tries without an answer, or the breaker is open. The order fails now, so the customer is not left
            // waiting. The gateway may still have taken the money, so VOIDING makes VoidJob cancel it there.
            log.warn("No answer from the gateway for order {}: {}", order.orderId(), e.getMessage());
            failed(order, PaymentStatus.VOIDING, null, PaymentFailed.Reason.GATEWAY_UNAVAILABLE);
        }
    }

    private void completed(StockReserved order, ChargeResult answer) {
        Payment payment = payments.save(new Payment(order.orderId(), order.totalAmount(), PaymentStatus.CAPTURED,
                answer.reference(), clock.instant()));
        outbox.add(PaymentCompleted.TYPE, order.orderId(),
                new PaymentCompleted(order.orderId(), payment.getId(), payment.getAmount()));
    }

    private void failed(StockReserved order, PaymentStatus status, String reference, PaymentFailed.Reason reason) {
        payments.save(new Payment(order.orderId(), order.totalAmount(), status, reference, clock.instant()));
        outbox.add(PaymentFailed.TYPE, order.orderId(), new PaymentFailed(order.orderId(), reason));
    }
}
