package com.ifrik.kyc;

import java.time.LocalDate;
import java.util.List;

/**
 * Contenu du dossier enregistré en brouillon. Les champs peuvent être vides : leur présence n'est exigée qu'à la
 * soumission. {@code version} est facultative au premier enregistrement, vérifiée si elle est fournie ensuite.
 */
public record KycDraft(String profileType, String lastName, String firstNames, LocalDate birthDate,
        String nationality, String residenceCountry, String phone, String email, String addressLine, String city,
        String idType, String idNumber, LocalDate idIssueDate, LocalDate idExpiryDate,
        List<ConsentAcceptance> acceptedConsents, Long version) {

    public record ConsentAcceptance(String code, String textVersion) {
    }
}
