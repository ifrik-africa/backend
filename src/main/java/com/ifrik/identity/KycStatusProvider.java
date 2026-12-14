package com.ifrik.identity;

import java.util.Optional;
import java.util.UUID;

/**
 * Fourni par le module kyc pour que le profil (GET /api/v1/me) affiche le statut KYC résumé,
 * sans que identity dépende de kyc. Vide si le client n'a pas encore de dossier.
 */
public interface KycStatusProvider {

    Optional<String> kycStatusOf(UUID userId);
}
