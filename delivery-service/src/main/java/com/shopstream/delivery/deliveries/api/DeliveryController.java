package com.shopstream.delivery.deliveries.api;

import com.shopstream.delivery.deliveries.application.DeliveryService;
import com.shopstream.delivery.riders.domain.Rider;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** For admins only, see SecurityConfig. */
@RestController
public class DeliveryController {

    private final DeliveryService deliveries;

    public DeliveryController(DeliveryService deliveries) {
        this.deliveries = deliveries;
    }

    @PostMapping("/api/deliveries/{orderId}/assign")
    public AssignedRider assign(@PathVariable UUID orderId, @Valid @RequestBody Assign request) {
        Rider rider = deliveries.assign(orderId, request.riderId());
        return new AssignedRider(orderId, rider.getName(), rider.getPhone());
    }

    public record Assign(@NotNull UUID riderId) {
    }

    /** The page shows this name until the Order service has heard about the rider through Kafka. */
    public record AssignedRider(UUID orderId, String riderName, String riderPhone) {
    }
}
