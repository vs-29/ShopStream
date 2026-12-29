package com.shopstream.delivery.deliveries.api;

import com.shopstream.delivery.deliveries.application.DeliveryService;
import com.shopstream.delivery.offers.application.OfferService;
import com.shopstream.delivery.riders.domain.Rider;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** For admins only, see SecurityConfig. */
@RestController
public class DeliveryController {

    private final DeliveryService deliveries;
    private final OfferService offers;

    public DeliveryController(DeliveryService deliveries, OfferService offers) {
        this.deliveries = deliveries;
        this.offers = offers;
    }

    /** The orders without a rider, oldest first. */
    @GetMapping("/api/deliveries/waiting")
    public List<OfferService.WaitingOrder> waiting() {
        return offers.waitingOrders();
    }

    /** Only needed when no rider accepts. Normally the OfferService finds one. */

    @PostMapping("/api/deliveries/{orderId}/assign")
    public AssignedRider assign(@PathVariable UUID orderId, @Valid @RequestBody Assign request) {
        Rider rider = deliveries.assign(orderId, request.riderId());
        return new AssignedRider(orderId, rider.getName(), rider.getPhone());
    }

    /** The rider typed 5 wrong codes. This gives them 5 new tries. */
    @PostMapping("/api/deliveries/{orderId}/unlock")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unlock(@PathVariable UUID orderId) {
        deliveries.unlock(orderId);
    }

    public record Assign(@NotNull UUID riderId) {
    }

    /** The page shows this name until the Order service has heard about the rider through Kafka. */
    public record AssignedRider(UUID orderId, String riderName, String riderPhone) {
    }
}
