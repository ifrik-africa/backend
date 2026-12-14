package com.ifrik.kyc;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Lectures pour les autres modules (éligibilité au transfert, tableau de bord, liste des clients). */
public interface KycQueries {

    boolean isValidated(UUID userId);

    Optional<KycStatus> statusOf(UUID userId);

    Map<UUID, KycStatus> statusesOf(Collection<UUID> userIds);

    Map<KycStatus, Long> countByStatus();

    /** File « KYC à traiter » : dossiers SUBMITTED, le plus ancien d'abord. */
    List<KycQueueItem> oldestSubmitted(int limit);
}
