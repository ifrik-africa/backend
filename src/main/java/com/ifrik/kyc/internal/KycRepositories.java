package com.ifrik.kyc.internal;

import com.ifrik.kyc.KycSide;
import com.ifrik.kyc.KycStatus;
import java.time.LocalDate;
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

    boolean existsByUserIdAndStatusAndIdExpiryDateAfter(UUID userId, KycStatus status, LocalDate today);

    @Query("select f.userId from KycFile f where upper(f.idNumber) = upper(?1)")
    List<UUID> findUserIdsByIdNumber(String idNumber);

    /** {@code pattern} en minuscules ; prénom puis nom, ou nom puis prénom. */
    @Query("""
            select f.userId from KycFile f where f.counterAgencyId = ?1
            and lower(concat(coalesce(f.firstNames, ''), ' ', coalesce(f.lastName, ''), ' ', coalesce(f.firstNames, '')))
                like ?2 escape '\\'
            order by f.lastName, f.firstNames""")
    List<UUID> findUserIdsByAgencyAndName(UUID agencyId, String pattern, Pageable pageable);

    List<KycFile> findByUserIdIn(Collection<UUID> userIds);

    List<KycFile> findByStatusOrderBySubmittedAtAsc(KycStatus status, Pageable pageable);

    @Query("select f.status, count(f) from KycFile f group by f.status")
    List<Object[]> countGroupedByStatus();
}

interface KycDocumentRepository extends JpaRepository<KycDocument, UUID> {

    List<KycDocument> findByKycFileIdOrderByUploadedAtAsc(UUID kycFileId);

    Optional<KycDocument> findByKycFileIdAndSideAndReplacedAtIsNull(UUID kycFileId, KycSide side);

    List<KycDocument> findByKycFileIdAndReplacedAtIsNull(UUID kycFileId);

    @Query("""
            select count(d) > 0 from KycDocument d, KycFile f where d.storedFileId = ?1 and f.id = d.kycFileId
            and f.checkedAt is not null and f.counterAgencyId in ?2""")
    boolean existsForAgencies(UUID storedFileId, Collection<UUID> agencyIds);
}

interface KycConsentRepository extends JpaRepository<KycConsent, UUID> {

    List<KycConsent> findByKycFileIdOrderByAcceptedAtAsc(UUID kycFileId);

    boolean existsByKycFileIdAndCodeAndTextVersion(UUID kycFileId, String code, String textVersion);
}

interface KycStatusHistoryRepository extends JpaRepository<KycStatusHistory, Long> {

    List<KycStatusHistory> findByKycFileIdOrderByIdAsc(UUID kycFileId);
}
