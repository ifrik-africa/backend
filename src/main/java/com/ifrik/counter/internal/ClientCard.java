package com.ifrik.counter.internal;

import com.ifrik.identity.UserSummary;
import com.ifrik.kyc.KycFileView;
import com.ifrik.kyc.KycSide;
import com.ifrik.kyc.KycStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Fiche d'un client au guichet. Les pièces jointes sont listées sans lien vers leur contenu : seuls les profils
 * autorisés peuvent les ouvrir. {@code version} est celle du dossier KYC, vide s'il n'existe pas encore.
 */
record ClientCard(UUID id, String displayName, String phone, boolean onlineAccount, String lastName, String firstNames,
        LocalDate birthDate, String nationality, String residenceCountry, String email, String addressLine,
        String city, String idType, String idNumber, LocalDate idIssueDate, LocalDate idExpiryDate, Kyc kyc,
        Long version) {

    /**
     * {@code canSendTransfer} : KYC validé et pièce encore valable. {@code decidedAt} et {@code decidedBy} : date et
     * auteur de la dernière décision.
     */
    record Kyc(String status, String statusReason, boolean expired, boolean editable, boolean canSendTransfer,
            List<Piece> documents, List<KycFileView.Consent> consents,
            List<KycFileView.RequiredConsent> requiredConsents, KycFileView.CounterCheck check, Instant submittedAt,
            Instant decidedAt, String decidedBy) {
    }

    record Piece(KycSide side, Instant uploadedAt) {
    }

    static ClientCard of(UserSummary client, KycFileView f) {
        List<Piece> pieces = f.documents().stream().filter(d -> d.replacedAt() == null)
                .map(d -> new Piece(d.side(), d.uploadedAt())).toList();
        Kyc kyc = new Kyc(f.status(), f.statusReason(), f.expired(), f.editable(),
                KycStatus.VALIDATED.name().equals(f.status()) && !f.expired(), pieces, f.consents(),
                f.requiredConsents(), f.counterCheck(), f.submittedAt(), f.decidedAt(), f.decidedByName());
        return new ClientCard(client.id(), client.displayName(), client.phone(), client.canSignIn(), f.lastName(),
                f.firstNames(), f.birthDate(), f.nationality(), f.residenceCountry(), f.email(), f.addressLine(),
                f.city(), f.idType(), f.idNumber(), f.idIssueDate(), f.idExpiryDate(), kyc, f.version());
    }
}
