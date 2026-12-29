package com.shopstream.delivery.riders.application;

import com.shopstream.delivery.offers.infrastructure.OfferRepository;
import com.shopstream.delivery.riders.domain.Rider;
import com.shopstream.delivery.riders.domain.RiderStatus;
import com.shopstream.delivery.riders.infrastructure.RiderRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Rider accounts, their login, and going online or offline. */
@Service
public class RiderService {

    // one shift, so a rider is not logged out on the way to a customer
    private static final Duration TOKEN_LIFETIME = Duration.ofHours(12);

    private final RiderRepository riders;
    private final OfferRepository offers;
    private final PasswordEncoder pins;
    private final JwtEncoder tokens;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public RiderService(RiderRepository riders, OfferRepository offers, PasswordEncoder pins, JwtEncoder tokens,
                        ApplicationEventPublisher events, Clock clock) {
        this.riders = riders;
        this.offers = offers;
        this.pins = pins;
        this.tokens = tokens;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public Rider create(String name, String phone, String pin) {
        if (riders.existsByPhone(phone)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This phone already has a rider account");
        }
        Rider rider = riders.save(new Rider(name, phone, pins.encode(pin), clock.instant()));
        events.publishEvent(new RiderChanged(rider.getId()));
        return rider;
    }

    @Transactional(readOnly = true)
    public List<Rider> all() {
        return riders.findAllByOrderByName();
    }

    @Transactional
    public Rider deactivate(UUID riderId) {
        Rider rider = get(riderId);
        if (rider.getStatus() == RiderStatus.ON_DELIVERY) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This rider is still delivering an order");
        }
        rider.deactivate();
        offers.rejectAllOf(riderId);
        events.publishEvent(new RiderChanged(riderId));
        return rider;
    }

    /** The same message for every mistake, so nobody can find out which phones have an account. */
    @Transactional(readOnly = true)
    public Login logIn(String phone, String pin) {
        Rider rider = riders.findByPhone(phone.trim())
                .filter(r -> r.isActive() && pins.matches(pin, r.getPinHash()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Wrong phone or PIN"));
        return new Login(tokenFor(rider), rider.getName(), "RIDER");
    }

    @Transactional
    public void setOnline(UUID riderId, boolean online) {
        Rider rider = get(riderId);
        if (!rider.isActive()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This rider account is switched off");
        }
        if (rider.getStatus() == RiderStatus.ON_DELIVERY) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Deliver your order first");
        }
        if (!online) {
            rider.goOffline();
            offers.rejectAllOf(riderId);
        } else if (rider.getStatus() == RiderStatus.OFFLINE) { // a second tap must not cost the rider their place
            rider.becomeFree(clock.instant());
        }
        events.publishEvent(new RiderChanged(riderId));
    }

    @Transactional(readOnly = true)
    public List<Rider> freeWithoutOffer() {
        return riders.findFreeWithoutOffer();
    }

    /** Whoever passes on an order lets the others go first. Else one rider who never answers would delay every order. */
    @Transactional
    public void backOfTheQueue(UUID riderId) {
        Rider rider = get(riderId);
        if (rider.getStatus() == RiderStatus.AVAILABLE) {
            rider.becomeFree(clock.instant());
        }
        events.publishEvent(new RiderChanged(riderId));
    }

    @Transactional(readOnly = true)
    public Rider get(UUID riderId) {
        return riders.findById(riderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Rider not found"));
    }

    private String tokenFor(Rider rider) {
        Instant now = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(rider.getId().toString())
                .claim("role", "RIDER")
                .issuedAt(now)
                .expiresAt(now.plus(TOKEN_LIFETIME))
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return tokens.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    public record Login(String token, String name, String role) {
    }
}
