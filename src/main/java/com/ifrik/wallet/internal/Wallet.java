package com.ifrik.wallet.internal;

import com.ifrik.shared.persistence.AuditedEntity;
import com.ifrik.wallet.PinStatus;
import com.ifrik.wallet.WalletStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "wallet")
class Wallet extends AuditedEntity {

    static final int MAX_PIN_ATTEMPTS = 3;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "country", nullable = false, updatable = false, length = 2)
    private String country;

    @Column(name = "pin_hash", length = 100)
    private String pinHash;

    @Column(name = "pin_attempts", nullable = false)
    private int pinAttempts;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private WalletStatus status;

    protected Wallet() {
    }

    Wallet(UUID userId, String country, String pinHash) {
        super(UUID.randomUUID());
        this.userId = userId;
        this.country = country;
        this.pinHash = pinHash;
        this.status = WalletStatus.ACTIVE;
    }

    PinStatus pinStatus() {
        return pinHash == null ? PinStatus.TO_CHOOSE
                : pinAttempts >= MAX_PIN_ATTEMPTS ? PinStatus.BLOCKED : PinStatus.SET;
    }

    /** {@code null} : à choisir de nouveau par le client. */
    void setPinHash(String pinHash) {
        this.pinHash = pinHash;
        this.pinAttempts = 0;
    }

    void pinFailed() {
        pinAttempts++;
    }

    void pinSucceeded() {
        pinAttempts = 0;
    }

    void setStatus(WalletStatus status) {
        this.status = status;
    }

    UUID getUserId() {
        return userId;
    }

    String getCountry() {
        return country;
    }

    String getPinHash() {
        return pinHash;
    }

    int getPinAttempts() {
        return pinAttempts;
    }

    WalletStatus getStatus() {
        return status;
    }
}
