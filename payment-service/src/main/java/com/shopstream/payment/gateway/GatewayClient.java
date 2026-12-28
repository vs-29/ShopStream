package com.shopstream.payment.gateway;

import com.shopstream.payment.gateway.PaymentGateway.ChargeResult;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Component;

/** Every call to the gateway goes through here: a time limit, a circuit breaker and up to 3 tries. */
@Component
public class GatewayClient {

    private final PaymentGateway gateway;
    private final CircuitBreaker breaker;
    private final Duration timeout;

    // each call runs in its own light thread, so we can stop waiting for it
    private final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();

    public GatewayClient(PaymentGateway gateway, CircuitBreaker breaker,
                         @Value("${shopstream.gateway.timeout}") Duration timeout) {
        this.gateway = gateway;
        this.breaker = breaker;
        this.timeout = timeout;
    }

    /**
     * Every try uses the same paymentKey, so a retry after a timeout cannot charge twice.
     * When the breaker is open this throws CallNotPermittedException, which is not retried.
     */
    @Retryable(includes = GatewayException.class, maxRetries = 2, delay = 200, jitter = 100)
    public ChargeResult charge(UUID paymentKey, long amount) throws GatewayException, CallNotPermittedException {
        return breaker.executeSupplier(() -> inTime(() -> gateway.charge(paymentKey, amount)));
    }

    public void cancel(UUID paymentKey) throws GatewayException {
        inTime(() -> {
            gateway.cancel(paymentKey);
            return null;
        });
    }

    /** Waits for an answer, but never longer than the timeout. */
    private <T> T inTime(Callable<T> call) {
        try {
            return threads.submit(call).get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            // We stop waiting, but the gateway may still be working on it. It may even take the money.
            throw new GatewayException("No answer within " + timeout.toMillis() + " ms", e);
        } catch (ExecutionException e) {
            throw new GatewayException("The call failed", e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new GatewayException("Stopped while waiting for the gateway", e);
        }
    }
}
