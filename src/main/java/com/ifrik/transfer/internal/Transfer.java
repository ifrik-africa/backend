package com.ifrik.transfer.internal;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import com.ifrik.collection.PayoutMethod;
import com.ifrik.shared.persistence.AuditedEntity;
import com.ifrik.shared.persistence.JsonMapConverter;
import com.ifrik.transfer.TransferStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.ColumnTransformer;

/** Agrégat transfert : taux, frais, total et bénéficiaire sont figés à la création. */
@Entity
@Table(name = "transfer")
class Transfer extends AuditedEntity {

    @Column(name = "reference", nullable = false, updatable = false, length = 20)
    private String reference;

    @Column(name = "sender_user_id", nullable = false, updatable = false)
    private UUID senderUserId;

    @JdbcTypeCode(SqlTypes.CHAR)

    @Column(name = "origin_country", nullable = false, updatable = false, length = 2)
    private String originCountry;

    @JdbcTypeCode(SqlTypes.CHAR)

    @Column(name = "destination_country", nullable = false, updatable = false, length = 2)
    private String destinationCountry;

    @Column(name = "amount_xaf", nullable = false, updatable = false)
    private long amountXaf;

    @Column(name = "fee_rate_bp", nullable = false, updatable = false)
    private int feeRateBp;

    @Column(name = "fee_xaf", nullable = false, updatable = false)
    private long feeXaf;

    @Column(name = "total_xaf", nullable = false, updatable = false)
    private long totalXaf;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private TransferStatus status;

    @Column(name = "status_reason")
    private String statusReason;

    @Column(name = "refund_required", nullable = false)
    private boolean refundRequired;

    @Enumerated(EnumType.STRING)
    @Column(name = "payout_method", nullable = false, updatable = false, length = 20)
    private PayoutMethod payoutMethod;

    @Column(name = "beneficiary_full_name", nullable = false, updatable = false, length = 150)
    private String beneficiaryFullName;

    @Column(name = "beneficiary_phone", nullable = false, updatable = false, length = 16)
    private String beneficiaryPhone;

    @JdbcTypeCode(SqlTypes.CHAR)

    @Column(name = "beneficiary_country", nullable = false, updatable = false, length = 2)
    private String beneficiaryCountry;

    @Convert(converter = JsonMapConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    @Column(name = "payout_details", nullable = false, updatable = false, columnDefinition = "jsonb")
    private Map<String, Object> payoutDetails = new LinkedHashMap<>();

    @Column(name = "pickup_code", updatable = false, length = 8)
    private String pickupCode;

    @Column(name = "idempotency_key", updatable = false, length = 64)
    private String idempotencyKey;

    @JdbcTypeCode(SqlTypes.CHAR)

    @Column(name = "idempotency_request_hash", updatable = false, length = 64)
    private String idempotencyRequestHash;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "purpose", updatable = false, length = 200)
    private String purpose;

    /** Agence qui a saisi la demande ; vide pour une demande faite en ligne. */
    @Column(name = "created_by_agency_id", updatable = false)
    private UUID createdByAgencyId;

    @Column(name = "collected_by_agency_id")
    private UUID collectedByAgencyId;

    @Column(name = "received_xaf")
    private Long receivedXaf;

    protected Transfer() {
    }

    record Frozen(String originCountry, String destinationCountry, long amountXaf, int feeRateBp, long feeXaf,
            long totalXaf, PayoutMethod payoutMethod, String beneficiaryFullName, String beneficiaryPhone,
            Map<String, Object> payoutDetails, String pickupCode, String purpose, UUID createdByAgencyId) {
    }

    Transfer(UUID id, String reference, UUID senderUserId, Frozen frozen, String idempotencyKey, String requestHash) {
        super(id);
        this.reference = reference;
        this.senderUserId = senderUserId;
        this.originCountry = frozen.originCountry();
        this.destinationCountry = frozen.destinationCountry();
        this.amountXaf = frozen.amountXaf();
        this.feeRateBp = frozen.feeRateBp();
        this.feeXaf = frozen.feeXaf();
        this.totalXaf = frozen.totalXaf();
        this.payoutMethod = frozen.payoutMethod();
        this.beneficiaryFullName = frozen.beneficiaryFullName();
        this.beneficiaryPhone = frozen.beneficiaryPhone();
        this.beneficiaryCountry = frozen.destinationCountry();
        this.payoutDetails = new LinkedHashMap<>(frozen.payoutDetails());
        this.pickupCode = frozen.pickupCode();
        this.purpose = frozen.purpose();
        this.createdByAgencyId = frozen.createdByAgencyId();
        this.idempotencyKey = idempotencyKey;
        this.idempotencyRequestHash = requestHash;
        this.status = TransferStatus.PENDING_DEPOSIT;
    }

    /** Change le statut ; le motif devient le dernier motif visible du client (vide si aucun). */
    void moveTo(TransferStatus next, String reason) {
        this.status = next;
        this.statusReason = reason;
    }

    void markRefundRequired() {
        this.refundRequired = true;
    }

    void markPaid(Instant when) {
        this.paidAt = when;
    }

    void markCollected(UUID agencyId, long receivedXaf) {
        this.collectedByAgencyId = agencyId;
        this.receivedXaf = receivedXaf;
    }

    /** Fonds confirmés et retrait pas encore fait : le code de retrait peut être montré. */
    boolean awaitsPickup() {
        return status == TransferStatus.DEPOSIT_CONFIRMED || status == TransferStatus.PROCESSING;
    }

    String getPurpose() {
        return purpose;
    }

    UUID getCreatedByAgencyId() {
        return createdByAgencyId;
    }

    UUID getCollectedByAgencyId() {
        return collectedByAgencyId;
    }

    Long getReceivedXaf() {
        return receivedXaf;
    }

    String getReference() {
        return reference;
    }

    UUID getSenderUserId() {
        return senderUserId;
    }

    String getOriginCountry() {
        return originCountry;
    }

    String getDestinationCountry() {
        return destinationCountry;
    }

    long getAmountXaf() {
        return amountXaf;
    }

    int getFeeRateBp() {
        return feeRateBp;
    }

    long getFeeXaf() {
        return feeXaf;
    }

    long getTotalXaf() {
        return totalXaf;
    }

    TransferStatus getStatus() {
        return status;
    }

    String getStatusReason() {
        return statusReason;
    }

    boolean isRefundRequired() {
        return refundRequired;
    }

    PayoutMethod getPayoutMethod() {
        return payoutMethod;
    }

    String getBeneficiaryFullName() {
        return beneficiaryFullName;
    }

    String getBeneficiaryPhone() {
        return beneficiaryPhone;
    }

    String getBeneficiaryCountry() {
        return beneficiaryCountry;
    }

    Map<String, Object> getPayoutDetails() {
        return payoutDetails;
    }

    /** Code secret du retrait en espèces ; vide pour les autres modes de réception. */
    String getPickupCode() {
        return pickupCode;
    }

    String getIdempotencyRequestHash() {
        return idempotencyRequestHash;
    }

    Instant getPaidAt() {
        return paidAt;
    }
}
