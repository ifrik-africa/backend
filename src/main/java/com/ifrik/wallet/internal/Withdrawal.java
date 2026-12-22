package com.ifrik.wallet.internal;

import com.ifrik.ledger.Charge;
import com.ifrik.shared.ApiException;
import com.ifrik.shared.ErrorCode;
import com.ifrik.shared.persistence.AuditedEntity;
import com.ifrik.wallet.WithdrawalStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "wallet_withdrawal")
class Withdrawal extends AuditedEntity {

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "agency_id", nullable = false, updatable = false)
    private UUID agencyId;

    @Column(name = "amount_xaf", nullable = false, updatable = false)
    private long amountXaf;

    @Column(name = "fee_xaf", nullable = false, updatable = false)
    private long feeXaf;

    @Column(name = "tax_xaf", nullable = false, updatable = false)
    private long taxXaf;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private WithdrawalStatus status;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "decided_at")
    private Instant decidedAt;

    protected Withdrawal() {
    }

    Withdrawal(UUID userId, UUID agencyId, Charge charge, Instant expiresAt) {
        super(UUID.randomUUID());
        this.userId = userId;
        this.agencyId = agencyId;
        this.amountXaf = charge.amountXaf();
        this.feeXaf = charge.feeXaf();
        this.taxXaf = charge.taxXaf();
        this.status = WithdrawalStatus.PENDING;
        this.expiresAt = expiresAt;
    }

    WithdrawalStatus statusAt(Instant now) {
        return status == WithdrawalStatus.PENDING && !now.isBefore(expiresAt) ? WithdrawalStatus.EXPIRED : status;
    }

    void decide(WithdrawalStatus decision, Instant now) {
        if (statusAt(now) != WithdrawalStatus.PENDING) {
            throw new ApiException(ErrorCode.INVALID_STATUS_TRANSITION, "Ce retrait n'est plus à confirmer.");
        }
        status = decision;
        decidedAt = now;
    }

    /** Montant, frais et taxe tels qu'annoncés au client, même si le barème a changé depuis. */
    Charge charge() {
        return new Charge(amountXaf, feeXaf, taxXaf);
    }

    UUID getUserId() {
        return userId;
    }

    UUID getAgencyId() {
        return agencyId;
    }

    Instant getExpiresAt() {
        return expiresAt;
    }

    Instant getDecidedAt() {
        return decidedAt;
    }
}
