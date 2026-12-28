package com.shopstream.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.shopstream.payment.gateway.GatewayException;
import com.shopstream.payment.gateway.SimulatedGateway;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** A unit test: no Spring and no Docker. */
class SimulatedGatewayTests {

    private final UUID key = UUID.randomUUID();

    @Test
    void theSameKeyTwiceIsOnePayment() {
        var gateway = new SimulatedGateway(0, Duration.ZERO, false);
        assertEquals(gateway.charge(key, 6000), gateway.charge(key, 6000));
    }

    @Test
    void aHundredPercentDeclinesEveryPayment() {
        var gateway = new SimulatedGateway(100, Duration.ZERO, false);
        assertFalse(gateway.charge(key, 6000).approved());
    }

    @Test
    void afterACancelALateChargeTakesNoMoney() {
        var gateway = new SimulatedGateway(0, Duration.ZERO, false);
        gateway.cancel(key);
        assertFalse(gateway.charge(key, 6000).approved());
        assertTrue(gateway.charge(UUID.randomUUID(), 6000).approved()); // other payments still work
    }

    @Test
    void whenItIsDownEveryCallFails() {
        var gateway = new SimulatedGateway(0, Duration.ZERO, true);
        assertThrows(GatewayException.class, () -> gateway.charge(key, 6000));
        assertThrows(GatewayException.class, () -> gateway.cancel(key));
    }
}
