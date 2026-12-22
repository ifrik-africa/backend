package com.ifrik.agency.internal;

import com.ifrik.agency.UvRequestStatus;
import com.ifrik.shared.ApiException;
import com.ifrik.shared.ErrorCode;
import com.ifrik.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "uv_request")
class UvRequest extends AuditedEntity {

    @Column(name = "agency_id", nullable = false, updatable = false)
    private UUID agencyId;

    @Column(name = "amount_xaf", nullable = false, updatable = false)
    private long amountXaf;

    @Column(name = "payment_reference", updatable = false, length = 100)
    private String paymentReference;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private UvRequestStatus status;

    @Column(name = "reason")
    private String reason;

    @Column(name = "decided_by")
    private UUID decidedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    protected UvRequest() {
    }

    UvRequest(UUID agencyId, long amountXaf, String paymentReference) {
        super(UUID.randomUUID());
        this.agencyId = agencyId;
        this.amountXaf = amountXaf;
        this.paymentReference = paymentReference;
        this.status = UvRequestStatus.PENDING;
    }

    void decide(UvRequestStatus decision, UUID by, String reason, Instant when) {
        if (status != UvRequestStatus.PENDING) {
            throw new ApiException(ErrorCode.INVALID_STATUS_TRANSITION);
        }
        this.status = decision;
        this.decidedBy = by;
        this.reason = reason;
        this.decidedAt = when;
    }

    UUID getAgencyId() {
        return agencyId;
    }

    long getAmountXaf() {
        return amountXaf;
    }

    String getPaymentReference() {
        return paymentReference;
    }

    UvRequestStatus getStatus() {
        return status;
    }

    String getReason() {
        return reason;
    }

    Instant getDecidedAt() {
        return decidedAt;
    }
}
