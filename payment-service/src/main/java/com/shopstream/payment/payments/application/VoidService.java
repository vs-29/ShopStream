package com.shopstream.payment.payments.application;

import com.shopstream.payment.gateway.GatewayClient;
import com.shopstream.payment.gateway.GatewayException;
import com.shopstream.payment.payments.domain.Payment;
import com.shopstream.payment.payments.domain.PaymentStatus;
import com.shopstream.payment.payments.infrastructure.PaymentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Makes the gateway cancel the payments of cancelled orders, so nobody pays for an order they do not get. */
@Service
public class VoidService {

    private static final Logger log = LoggerFactory.getLogger(VoidService.class);

    private final PaymentRepository payments;
    private final GatewayClient gateway;

    public VoidService(PaymentRepository payments, GatewayClient gateway) {
        this.payments = payments;
        this.gateway = gateway;
    }

    /** No @Transactional here: each save is its own small transaction, so one failure does not undo the others. */
    public void cancelUnclearPayments() {
        for (Payment payment : payments.findTop100ByStatusOrderByCreatedAt(PaymentStatus.VOIDING)) {
            try {
                gateway.cancel(payment.getOrderId()); // the payment key is the order id
            } catch (GatewayException e) {
                log.warn("Could not cancel the payment of order {} yet, trying again soon", payment.getOrderId());
                return;
            }
            payment.markVoided();
            payments.save(payment);
            log.info("The payment of order {} is cancelled at the gateway", payment.getOrderId());
        }
    }
}
