package com.ifrik.agency.internal;

import com.ifrik.agency.AgencyPermission;
import com.ifrik.agency.AgencyStatus;
import com.ifrik.agency.AgencyType;
import com.ifrik.shared.persistence.AuditedEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "agency")
class Agency extends AuditedEntity {

    @Column(name = "code", nullable = false, updatable = false, length = 20)
    private String code;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false, length = 20)
    private AgencyType type;

    @Column(name = "super_partner_id", updatable = false)
    private UUID superPartnerId;

    @Column(name = "manager_user_id", nullable = false, updatable = false)
    private UUID managerUserId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "country", nullable = false, updatable = false, length = 2)
    private String country;

    @Column(name = "city", nullable = false, length = 100)
    private String city;

    @Column(name = "address", length = 200)
    private String address;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AgencyStatus status;

    @Column(name = "low_balance_threshold_xaf", nullable = false)
    private long lowBalanceThresholdXaf;

    @ElementCollection(fetch = FetchType.EAGER)
    @BatchSize(size = 100)
    @CollectionTable(name = "agency_permission", joinColumns = @JoinColumn(name = "agency_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "permission", nullable = false, length = 30)
    private Set<AgencyPermission> permissions = new HashSet<>();

    protected Agency() {
    }

    Agency(String code, String name, UUID superPartnerId, UUID managerUserId, String country, String city,
            String address) {
        super(UUID.randomUUID());
        this.code = code;
        this.name = name;
        this.type = superPartnerId == null ? AgencyType.SUPER_PARTNER : AgencyType.AGENT;
        this.superPartnerId = superPartnerId;
        this.managerUserId = managerUserId;
        this.country = country;
        this.city = city;
        this.address = address;
        this.status = AgencyStatus.ACTIVE;
    }

    void setStatus(AgencyStatus status) {
        this.status = status;
    }

    void setPermissions(Set<AgencyPermission> wanted) {
        permissions.retainAll(wanted);
        permissions.addAll(wanted);
    }

    /** Copie triée, dans l'ordre de l'énumération. */
    Set<AgencyPermission> getPermissions() {
        return permissions.isEmpty() ? Set.of() : EnumSet.copyOf(permissions);
    }

    void setLowBalanceThresholdXaf(long threshold) {
        this.lowBalanceThresholdXaf = threshold;
    }

    long getLowBalanceThresholdXaf() {
        return lowBalanceThresholdXaf;
    }

    String getCode() {
        return code;
    }

    String getName() {
        return name;
    }

    AgencyType getType() {
        return type;
    }

    UUID getSuperPartnerId() {
        return superPartnerId;
    }

    UUID getManagerUserId() {
        return managerUserId;
    }

    String getCountry() {
        return country;
    }

    String getCity() {
        return city;
    }

    String getAddress() {
        return address;
    }

    AgencyStatus getStatus() {
        return status;
    }
}
