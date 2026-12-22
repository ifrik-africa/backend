package com.ifrik.wallet.internal;

import com.ifrik.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "merchant")
class Merchant extends AuditedEntity {

    @Column(name = "code", nullable = false, updatable = false, length = 10)
    private String code;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "active", nullable = false)
    private boolean active;

    protected Merchant() {
    }

    Merchant(String code, String name, UUID userId) {
        super(UUID.randomUUID());
        this.code = code;
        this.name = name;
        this.userId = userId;
        this.active = true;
    }

    void setActive(boolean active) {
        this.active = active;
    }

    String getCode() {
        return code;
    }

    String getName() {
        return name;
    }

    UUID getUserId() {
        return userId;
    }

    boolean isActive() {
        return active;
    }
}
