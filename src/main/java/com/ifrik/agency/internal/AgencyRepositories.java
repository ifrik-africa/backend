package com.ifrik.agency.internal;

import com.ifrik.agency.AgencyStatus;
import com.ifrik.agency.AgencyType;
import com.ifrik.agency.UvRequestStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface AgencyRepository extends JpaRepository<Agency, UUID> {

    Optional<Agency> findByManagerUserId(UUID managerUserId);

    List<Agency> findBySuperPartnerIdOrderByCodeAsc(UUID superPartnerId);

    @Query("""
            select a from Agency a where (:type is null or a.type = :type) and (:status is null or a.status = :status)
            and (:superPartnerId is null or a.superPartnerId = :superPartnerId)
            and (:country is null or a.country = :country)""")
    Page<Agency> search(AgencyType type, AgencyStatus status, UUID superPartnerId, String country, Pageable pageable);

    @Query(value = "select nextval('agency_code_seq')", nativeQuery = true)
    long nextCodeNumber();
}

interface UvRequestRepository extends JpaRepository<UvRequest, UUID> {

    Page<UvRequest> findByAgencyId(UUID agencyId, Pageable pageable);

    @Query("""
            select r from UvRequest r where (:status is null or r.status = :status)
            and r.agencyId in (select a.id from Agency a where a.superPartnerId = :superPartnerId)""")
    Page<UvRequest> findForSuperPartner(UUID superPartnerId, UvRequestStatus status, Pageable pageable);

    @Query("""
            select r from UvRequest r where (:status is null or r.status = :status)
            and r.agencyId in (select a.id from Agency a where a.superPartnerId is null)""")
    Page<UvRequest> findForIfrik(UvRequestStatus status, Pageable pageable);
}
