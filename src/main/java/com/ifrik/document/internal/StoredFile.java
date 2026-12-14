package com.ifrik.document.internal;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import com.ifrik.document.FilePurpose;
import com.ifrik.document.StoredFileRef;
import com.ifrik.shared.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "stored_file")
class StoredFile extends BaseEntity {

    @Column(name = "owner_user_id", nullable = false)
    private UUID ownerUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "purpose", nullable = false, length = 20)
    private FilePurpose purpose;

    @Column(name = "original_name", nullable = false, length = 255)
    private String originalName;

    @Column(name = "content_type", nullable = false, length = 100)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @JdbcTypeCode(SqlTypes.CHAR)

    @Column(name = "sha256", nullable = false, length = 64)
    private String sha256;

    @Column(name = "storage_key", nullable = false, length = 100)
    private String storageKey;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected StoredFile() {
    }

    StoredFile(UUID ownerUserId, FilePurpose purpose, String originalName, String contentType, long sizeBytes,
            String sha256, String storageKey, Instant createdAt) {
        super(UUID.randomUUID());
        this.ownerUserId = ownerUserId;
        this.purpose = purpose;
        this.originalName = originalName;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.sha256 = sha256;
        this.storageKey = storageKey;
        this.createdAt = createdAt;
    }

    String getStorageKey() {
        return storageKey;
    }

    StoredFileRef toRef() {
        return new StoredFileRef(getId(), ownerUserId, purpose, originalName, contentType, sizeBytes, sha256, createdAt);
    }
}
