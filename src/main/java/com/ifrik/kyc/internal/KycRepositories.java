package com.ifrik.kyc.internal;

import com.ifrik.kyc.KycSide;
import com.ifrik.kyc.KycStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

interface KycFileRepository extends JpaRepository<KycFile, UUID>, JpaSpecificationExecutor<KycFile> {

    Optional<KycFile> findByUserId(UUID userId);

    boolean existsByUserIdAndStatus(UUID userId, KycStatus status);

    List<KycFile> findByUserIdIn(Collection<UUID> userIds);

    List<KycFile> findByStatusOrderBySubmittedAtAsc(KycStatus status, Pageable pageable);

    @Query("select f.status, count(f) from KycFile f group by f.status")
    List<Object[]> countGroupedByStatus();
}

interface KycDocumentRepository extends JpaRepository<KycDocument, UUID> {

    List<KycDocument> findByKycFileIdOrderByUploadedAtAsc(UUID kycFileId);

    Optional<KycDocument> findByKycFileIdAndSideAndReplacedAtIsNull(UUID kycFileId, KycSide side);
}

interface KycConsentRepository extends JpaRepository<KycConsent, UUID> {

    List<KycConsent> findByKycFileIdOrderByAcceptedAtAsc(UUID kycFileId);

    boolean existsByKycFileIdAndCodeAndTextVersion(UUID kycFileId, String code, String textVersion);
}

interface KycStatusHistoryRepository extends JpaRepository<KycStatusHistory, Long> {

    List<KycStatusHistory> findByKycFileIdOrderByIdAsc(UUID kycFileId);
}
