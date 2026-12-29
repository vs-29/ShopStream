package com.shopstream.delivery.riders.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/** Someone who brings orders to customers. An admin creates the account. */
@Entity
@Table(name = "riders")
public class Rider {

    @Id
    private UUID id;

    private String name;
    private String phone;
    private String pinHash;

    // false: this rider no longer works here and cannot log in
    private boolean active;

    @Enumerated(EnumType.STRING)
    private RiderStatus status;

    // The rider's place in the queue: the longest free goes first. Empty while the rider is not free.
    private Instant freeSince;

    private Instant createdAt;

    // Two admins can both read "this rider is free" before either one saves. The version refuses the second save.
    @Version
    private Long version;

    // for Hibernate
    protected Rider() {
    }

    // for us
    public Rider(String name, String phone, String pinHash, Instant createdAt) {
        this.id = UUID.randomUUID();
        this.name = name;
        this.phone = phone;
        this.pinHash = pinHash;
        this.active = true;
        this.status = RiderStatus.OFFLINE;
        this.createdAt = createdAt;
    }

    /** Joins the queue, at the end. */
    public void becomeFree(Instant now) {
        this.status = RiderStatus.AVAILABLE;
        this.freeSince = now;
    }

    public void startDelivery() {
        leaveQueue(RiderStatus.ON_DELIVERY);
    }

    public void goOffline() {
        leaveQueue(RiderStatus.OFFLINE);
    }

    public void deactivate() {
        this.active = false;
        goOffline();
    }

    private void leaveQueue(RiderStatus next) {
        this.status = next;
        this.freeSince = null;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getPhone() {
        return phone;
    }

    public String getPinHash() {
        return pinHash;
    }

    public boolean isActive() {
        return active;
    }

    public RiderStatus getStatus() {
        return status;
    }

    public Instant getFreeSince() {
        return freeSince;
    }
}
