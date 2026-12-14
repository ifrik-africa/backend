package com.ifrik.kyc.internal;

import com.ifrik.shared.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "kyc_consent")
class KycConsent extends BaseEntity {

    @Column(name = "kyc_file_id", nullable = false, updatable = false)
    private UUID kycFileId;

    @Column(name = "code", nullable = false, length = 50)
    private String code;

    @Column(name = "text_version", nullable = false, length = 20)
    private String textVersion;

    @Column(name = "accepted_at", nullable = false)
    private Instant acceptedAt;

    protected KycConsent() {
    }

    KycConsent(UUID kycFileId, String code, String textVersion, Instant acceptedAt) {
        super(UUID.randomUUID());
        this.kycFileId = kycFileId;
        this.code = code;
        this.textVersion = textVersion;
        this.acceptedAt = acceptedAt;
    }

    String getCode() {
        return code;
    }

    String getTextVersion() {
        return textVersion;
    }

    Instant getAcceptedAt() {
        return acceptedAt;
    }
}
