package com.shopstream.delivery;

import static com.shopstream.delivery.deliveries.domain.DeliveryStatus.ASSIGNED;
import static com.shopstream.delivery.deliveries.domain.DeliveryStatus.DELIVERED;
import static com.shopstream.delivery.deliveries.domain.DeliveryStatus.PICKED_UP;
import static com.shopstream.delivery.deliveries.domain.DeliveryStatus.UNASSIGNED;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.shopstream.delivery.deliveries.domain.DeliveryStatus;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A unit test: no Spring and no Docker. */
class DeliveryStatusTests {

    @Test
    void eachStepHasExactlyOneNextStep() {
        assertEquals(List.of(ASSIGNED), nextAfter(UNASSIGNED));
        assertEquals(List.of(PICKED_UP), nextAfter(ASSIGNED));
        assertEquals(List.of(DELIVERED), nextAfter(PICKED_UP));
        assertEquals(List.of(), nextAfter(DELIVERED));
    }

    private List<DeliveryStatus> nextAfter(DeliveryStatus now) {
        return Arrays.stream(DeliveryStatus.values()).filter(now::canMoveTo).toList();
    }
}
