package com.ifrik.kyc;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Dossier KYC. Côté client : pièces actives, historique avec l'auteur montré comme « YOU » ou « IFRIK ».
 * Côté opérateur : en plus le compte du client, toutes les pièces (y compris remplacées), l'auteur réel de chaque
 * entrée, l'auteur de la décision, le contrôle fait au guichet et les actions possibles. {@code expired} : dossier
 * validé dont la pièce a expiré ; il redevient modifiable pour être mis à jour.
 */
public record KycFileView(
        UUID id,
        String status,
        String statusReason,
        String profileType,
        String lastName,
        String firstNames,
        LocalDate birthDate,
        String nationality,
        String residenceCountry,
        String phone,
        String email,
        String addressLine,
        String city,
        String idType,
        String idNumber,
        LocalDate idIssueDate,
        LocalDate idExpiryDate,
        List<Document> documents,
        List<Consent> consents,
        List<RequiredConsent> requiredConsents,
        List<HistoryEntry> history,
        boolean editable,
        boolean expired,
        Instant submittedAt,
        Instant decidedAt,
        String decidedByName,
        CounterCheck counterCheck,
        Instant createdAt,
        Instant updatedAt,
        Long version,
        Client client,
        List<String> availableActions) {

    public record Document(UUID id, KycSide side, UUID fileId, String originalName, String contentType, long sizeBytes,
            Instant uploadedAt, Instant replacedAt) {
    }

    public record Consent(String code, String textVersion, Instant acceptedAt) {
    }

    public record RequiredConsent(String code, String textVersion) {
    }

    /** {@code actor} vaut YOU ou IFRIK ; {@code actorUserId} et {@code actorName} ne sont remplis que pour le back-office. */
    public record HistoryEntry(long id, String fromStatus, String toStatus, String reason, String actor,
            UUID actorUserId, String actorName, Instant createdAt) {
    }

    /** Contrôle d'identité consigné par l'agent ; vide si le client a fait son dossier en ligne. */
    public record CounterCheck(UUID agencyId, String agencyLabel, UUID checkedByUserId, String checkedByName,
            Instant checkedAt, String note) {
    }

    public record Client(UUID userId, String displayName, String email, String phone) {
    }
}
