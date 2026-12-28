package com.shopstream.payment.gateway;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class GatewayConfig {

    /**
     * Works like the fuse in your house. When at least half of the last 10 calls failed, it "opens":
     * for 30 seconds every call fails at once, without bothering the gateway.
     * After that it lets 2 calls through to see whether the gateway works again.
     */
    @Bean
    CircuitBreaker gatewayBreaker() {
        return CircuitBreaker.of("payment-gateway", CircuitBreakerConfig.custom()
                .slidingWindowSize(10)
                .minimumNumberOfCalls(5)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(30))
                .permittedNumberOfCallsInHalfOpenState(2)
                .build());
    }
}
