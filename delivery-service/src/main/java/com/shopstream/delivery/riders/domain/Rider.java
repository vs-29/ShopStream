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

    public void setStatus(RiderStatus status) {
        this.status = status;
    }

    public void deactivate() {
        this.active = false;
        this.status = RiderStatus.OFFLINE;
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
}
