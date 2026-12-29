package com.shopstream.delivery.riders.api;

import com.shopstream.delivery.deliveries.application.DeliveryService;
import com.shopstream.delivery.deliveries.domain.Delivery;
import com.shopstream.delivery.deliveries.domain.DeliveryStatus;
import com.shopstream.delivery.offers.application.OfferService;
import com.shopstream.delivery.riders.application.RiderService;
import com.shopstream.delivery.riders.domain.Rider;
import com.shopstream.delivery.riders.domain.RiderStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Everything the rider's page needs. The rider id always comes from the token, so a rider can only act as themself. */
@RestController
public class RiderAppController {

    private final RiderService riders;
    private final DeliveryService deliveries;
    private final OfferService offers;
    private final LiveRiders liveRiders;
    private final Clock clock;

    public RiderAppController(RiderService riders, DeliveryService deliveries, OfferService offers,
                              LiveRiders liveRiders, Clock clock) {
        this.riders = riders;
        this.deliveries = deliveries;
        this.offers = offers;
        this.liveRiders = liveRiders;
        this.clock = clock;
    }

    @PostMapping("/api/rider/login")
    public RiderService.Login logIn(@Valid @RequestBody LogInRequest request) {
        return riders.logIn(request.phone(), request.pin());
    }

    @GetMapping("/api/rider/me")
    public Me me(@AuthenticationPrincipal Jwt token) {
        Rider rider = riders.get(riderId(token));
        return new Me(rider.getName(), rider.getStatus(),
                deliveries.current(rider.getId()).map(CurrentDelivery::of).orElse(null),
                offers.openOfferOf(rider.getId()).orElse(null));
    }

    @PostMapping("/api/rider/online")
    public Me goOnline(@AuthenticationPrincipal Jwt token) {
        riders.setOnline(riderId(token), true);
        return me(token);
    }

    @PostMapping("/api/rider/offline")
    public Me goOffline(@AuthenticationPrincipal Jwt token) {
        riders.setOnline(riderId(token), false);
        return me(token);
    }

    @PostMapping("/api/rider/offers/{offerId}/accept")
    public Me accept(@AuthenticationPrincipal Jwt token, @PathVariable UUID offerId) {
        offers.accept(offerId, riderId(token));
        return me(token);
    }

    @PostMapping("/api/rider/offers/{offerId}/reject")
    public Me reject(@AuthenticationPrincipal Jwt token, @PathVariable UUID offerId) {
        offers.reject(offerId, riderId(token));
        return me(token);
    }

    @PostMapping("/api/rider/deliveries/{orderId}/picked-up")
    public Me pickedUp(@AuthenticationPrincipal Jwt token, @PathVariable UUID orderId) {
        deliveries.pickUp(orderId, riderId(token));
        return me(token);
    }

    @PostMapping("/api/rider/deliveries/{orderId}/delivered")
    public Me delivered(@AuthenticationPrincipal Jwt token, @PathVariable UUID orderId,
                        @Valid @RequestBody(required = false) HandOver handOver) {
        deliveries.deliver(orderId, riderId(token), handOver == null ? null : handOver.otp());
        return me(token);
    }

    /** A line that stays open, like /api/orders/stream. Admins use it too, to see who is free. */
    @GetMapping(path = "/api/rider/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@AuthenticationPrincipal Jwt token) {
        Duration tokenLeft = Duration.between(clock.instant(), token.getExpiresAt());
        return liveRiders.open(riderId(token), "ADMIN".equals(token.getClaimAsString("role")), tokenLeft);
    }

    private UUID riderId(Jwt token) {
        return UUID.fromString(token.getSubject());
    }

    public record LogInRequest(@NotBlank String phone, @NotBlank String pin) {
    }

    /** otp is the code the customer told the rider. */
    public record HandOver(@Pattern(regexp = "[0-9]{4}", message = "must be 4 digits") String otp) {
    }

    /** delivery is empty when the rider has nothing to deliver, and offer when nobody is asking them anything. */
    public record Me(String name, RiderStatus status, CurrentDelivery delivery, OfferService.OpenOffer offer) {
    }

    public record CurrentDelivery(UUID orderId, Long orderNumber, DeliveryStatus status, boolean readyForPickup,
                                  String dropAddress, String customerName, String customerPhone, int itemCount,
                                  long amountToCollect, boolean otpNeeded, boolean otpLocked) {

        static CurrentDelivery of(Delivery d) {
            return new CurrentDelivery(d.getOrderId(), d.getOrderNumber(), d.getStatus(), d.isReadyForPickup(),
                    d.getDropAddress(), d.getCustomerName(), d.getCustomerPhone(), d.getItemCount(),
                    d.getAmountToCollect(), d.needsOtp(), d.isOtpLocked());
        }
    }
}
