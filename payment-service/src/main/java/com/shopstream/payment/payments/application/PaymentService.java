package com.shopstream.payment.payments.application;

import com.shopstream.events.OrderCancelled;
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

        // We were down, or the event was slow. The Order service cancels this order itself, so nobody needs an answer.
        if (order.payBefore() != null && clock.instant().isAfter(order.payBefore())) {
            log.warn("Order {} had to be paid before {}, so we do not charge it", order.orderId(), order.payBefore());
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

    /**
     * The order is cancelled, so we must not keep or take any money for it. VOIDING makes VoidJob cancel the payment
     * at the gateway, which gives the money back if it was taken.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void orderCancelled(OrderCancelled order) {
        Payment payment = payments.findByOrderId(order.orderId()).orElse(null);
        if (payment != null) {
            if (payment.getStatus() == PaymentStatus.CAPTURED) {
                log.warn("Order {} was cancelled after it was paid, giving the money back", order.orderId());
                payment.startVoiding();
            }
            return; // in every other status there is no money, or VoidJob is already busy with it
        }
        if (!OrderCancelled.TIMEOUT.equals(order.reason())) {
            return; // the stock was refused, so we were never asked to charge
        }
        // We know of no payment, but we may have crashed right after the gateway took the money. Or we may be
        // charging right now. This row settles both: order_id is unique, so a payment that is still busy cannot be
        // saved any more. Kafka brings its event again, and then pay() finds this row and stops.
        payments.save(new Payment(order.orderId(), order.totalAmount(), PaymentStatus.VOIDING, null, clock.instant()));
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
