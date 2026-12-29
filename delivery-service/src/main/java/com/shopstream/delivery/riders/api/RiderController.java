package com.shopstream.delivery.riders.api;

import com.shopstream.delivery.deliveries.application.DeliveryService;
import com.shopstream.delivery.riders.application.RiderService;
import com.shopstream.delivery.riders.domain.Rider;
import com.shopstream.delivery.riders.domain.RiderStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Rider accounts, for admins only. SecurityConfig keeps everyone else out. */
@RestController
public class RiderController {

    private final RiderService riders;
    private final DeliveryService deliveries;

    public RiderController(RiderService riders, DeliveryService deliveries) {
        this.riders = riders;
        this.deliveries = deliveries;
    }

    @PostMapping("/api/riders")
    @ResponseStatus(HttpStatus.CREATED)
    public RiderResponse create(@Valid @RequestBody NewRider request) {
        return RiderResponse.of(riders.create(request.name(), request.phone(), request.pin()), null);
    }

    @GetMapping("/api/riders")
    public List<RiderResponse> all() {
        Map<UUID, UUID> locked = deliveries.lockedOrders();
        return riders.all().stream().map(r -> RiderResponse.of(r, locked.get(r.getId()))).toList();
    }

    @PostMapping("/api/riders/{id}/deactivate")
    public RiderResponse deactivate(@PathVariable UUID id) {
        return RiderResponse.of(riders.deactivate(id), null);
    }

    public record NewRider(
            @NotBlank @Size(max = 100) String name,
            @NotNull @Pattern(regexp = "\\+?[0-9]{10,15}", message = "must be 10 to 15 digits") String phone,
            @NotNull @Pattern(regexp = "[0-9]{4}", message = "must be 4 digits") String pin) {
    }

    /**
     * Never contains the PIN, not even the scrambled one.
     * freeSince is the rider's place in the queue: the oldest is asked first. Empty when the rider is not free.
     * lockedOrderId is the order this rider cannot hand over after 5 wrong codes. Usually empty.
     */
    public record RiderResponse(UUID id, String name, String phone, RiderStatus status, boolean active,
                                Instant freeSince, UUID lockedOrderId) {

        static RiderResponse of(Rider r, UUID lockedOrderId) {
            return new RiderResponse(r.getId(), r.getName(), r.getPhone(), r.getStatus(), r.isActive(),
                    r.getFreeSince(), lockedOrderId);
        }
    }
}
