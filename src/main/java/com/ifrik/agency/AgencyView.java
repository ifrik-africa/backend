package com.ifrik.agency;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/** {@code superPartnerId} est vide pour un super partenaire. Seuil d'alerte à 0 : pas d'alerte. */
public record AgencyView(UUID id, String code, String name, AgencyType type, UUID superPartnerId, UUID managerUserId,
        String managerName, String country, String city, String address, AgencyStatus status, Set<AgencyPermission> permissions, long uvBalanceXaf,
        long commissionBalanceXaf, long lowBalanceThresholdXaf, Instant createdAt, Long version) {
}
