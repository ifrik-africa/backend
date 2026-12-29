package com.ifrik.kyc;

import com.ifrik.shared.Actor;
import com.ifrik.shared.PageResponse;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Pageable;

/**
 * KYC manuel au guichet (ADR 0006) : l'agent remplit le dossier du client présent, joint sa pièce et consigne son
 * contrôle, puis IFRIK ou une agence habilitée décide. L'appelant a déjà vérifié l'agence et ses habilitations.
 */
public interface CounterKyc {

    /** Agence qui agit ; {@code label} est recopié dans le dossier. */
    record Desk(Actor actor, UUID agencyId, String label) {
    }

    /** Dossier d'un client ; statut NOT_SUBMITTED s'il n'existe pas encore. */
    KycFileView find(UUID clientUserId);

    KycFileView save(Desk desk, UUID clientUserId, KycDraft draft);

    KycFileView uploadDocument(Desk desk, UUID clientUserId, KycSide side, String originalName, byte[] content);

    /**
     * Consigne le contrôle de l'agent (auteur, agence, date, remarque) et soumet le dossier. E-mail, adresse et ville
     * sont facultatifs au guichet.
     */
    KycFileView check(Desk desk, UUID clientUserId, Long version, String note);

    List<UUID> clientsByIdNumber(String idNumber);

    /** Clients dont le dossier est tenu par cette agence, par nom ou prénom. */
    List<UUID> clientsByName(UUID agencyId, String name, int limit);

    // Décision par une agence habilitée : seulement les dossiers contrôlés dans ces agences, sinon 404.

    PageResponse<KycSummaryView> search(Set<UUID> agencyIds, List<KycStatus> statuses, Pageable pageable);

    KycFileView get(Set<UUID> agencyIds, UUID kycFileId);

    KycFileView validate(Actor actor, Set<UUID> agencyIds, UUID kycFileId, Long version);

    KycFileView requestComplement(Actor actor, Set<UUID> agencyIds, UUID kycFileId, Long version, String reason);

    KycFileView reject(Actor actor, Set<UUID> agencyIds, UUID kycFileId, Long version, String reason);

    /** Vrai si ce fichier est une pièce d'un dossier que ces agences peuvent décider. */
    boolean isReviewable(Set<UUID> agencyIds, UUID storedFileId);
}
