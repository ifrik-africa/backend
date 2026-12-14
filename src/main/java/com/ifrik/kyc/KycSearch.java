package com.ifrik.kyc;

import java.time.LocalDate;
import java.util.List;

/** Filtres de la liste opérateur : statuts, période de soumission (dates incluses), texte (nom, téléphone, e-mail). */
public record KycSearch(List<KycStatus> statuses, LocalDate submittedFrom, LocalDate submittedTo, String query) {
}
