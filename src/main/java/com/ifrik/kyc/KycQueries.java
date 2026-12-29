package com.ifrik.kyc;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Lectures pour les autres modules (éligibilité au transfert, tableau de bord, liste des clients). */
public interface KycQueries {

    /** KYC validé et pièce d'identité encore valable : il n'est fait qu'une fois tant que la pièce est valable. */
    boolean isValidated(UUID userId);

    /** KYC validé, mais pièce expirée depuis : le dossier est à mettre à jour. */
    boolean isExpired(UUID userId);

    Optional<KycStatus> statusOf(UUID userId);

    Map<UUID, KycStatus> statusesOf(Collection<UUID> userIds);

    Map<KycStatus, Long> countByStatus();

    /** File « KYC à traiter » : dossiers SUBMITTED, le plus ancien d'abord. */
    List<KycQueueItem> oldestSubmitted(int limit);
}
