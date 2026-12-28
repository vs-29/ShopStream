package com.shopstream.payment.gateway;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Pretends to be a payment company. No real money moves.
 * It remembers payments in memory only, so it forgets them when this service restarts. A real gateway would not.
 */
@Component
public class SimulatedGateway implements PaymentGateway {

    private static final Logger log = LoggerFactory.getLogger(SimulatedGateway.class);

    private final int declinePercent;
    private final Duration delay;
    private final boolean down;

    // the gateway's own notebook: its answer for each payment key
    private final Map<UUID, ChargeResult> answers = new ConcurrentHashMap<>();

    public SimulatedGateway(@Value("${shopstream.gateway.simulated.decline-percent}") int declinePercent,
                            @Value("${shopstream.gateway.simulated.delay}") Duration delay,
                            @Value("${shopstream.gateway.simulated.down}") boolean down) {
        this.declinePercent = declinePercent;
        this.delay = delay;
        this.down = down;
    }

    @Override
    public ChargeResult charge(UUID paymentKey, long amount) {
        failIfDown();
        // computeIfAbsent: only a key we have never seen is charged
        ChargeResult answer = answers.computeIfAbsent(paymentKey, key -> decide(key, amount));
        waitForDelay(); // the money is already taken here, only the answer is late
        return answer;
    }

    @Override
    public void cancel(UUID paymentKey) {
        failIfDown();
        ChargeResult before = answers.put(paymentKey, new ChargeResult(false, "cancelled"));
        boolean charged = before != null && before.approved();
        log.info("Gateway: payment {} cancelled, {}", paymentKey, charged ? "money given back" : "nothing was taken");
    }

    private ChargeResult decide(UUID paymentKey, long amount) {
        // nextInt(100) gives 0 to 99, so 0 percent never declines and 100 percent always does
        boolean approved = ThreadLocalRandom.current().nextInt(100) >= declinePercent;
        log.info("Gateway: {} paise for payment {}: {}", amount, paymentKey, approved ? "approved" : "declined");
        return new ChargeResult(approved, "SIM-" + UUID.randomUUID());
    }

    private void failIfDown() {
        if (down) {
            throw new GatewayException("The gateway is down");
        }
    }

    private void waitForDelay() {
        try {
            Thread.sleep(delay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
