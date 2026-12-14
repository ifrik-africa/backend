package com.ifrik.shared;

import org.springframework.http.HttpStatus;

/**
 * Codes d'erreur stables renvoyés dans la propriété {@code code} des réponses Problem Details (RFC 9457).
 * Le front traduit le code ; le texte {@code detail} est en français.
 */
public enum ErrorCode {
    VALIDATION_ERROR(HttpStatus.BAD_REQUEST, "Certaines données sont invalides."),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Identifiant ou mot de passe incorrect."),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "Veuillez vous connecter."),
    INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "Session expirée, veuillez vous reconnecter."),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "Vous n'avez pas accès à cette action."),
    KYC_NOT_VALIDATED(HttpStatus.FORBIDDEN, "Finalisez la vérification de votre identité pour créer un transfert."),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "Ressource introuvable."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "Méthode non autorisée sur cette ressource."),
    NOT_ACCEPTABLE(HttpStatus.NOT_ACCEPTABLE, "Format de réponse non disponible."),
    EMAIL_ALREADY_USED(HttpStatus.CONFLICT, "Cette adresse e-mail est déjà utilisée."),
    PHONE_ALREADY_USED(HttpStatus.CONFLICT, "Ce numéro de téléphone est déjà utilisé."),
    VERSION_CONFLICT(HttpStatus.CONFLICT, "Cette ressource a été modifiée entre-temps. Rechargez-la."),
    INVALID_STATUS_TRANSITION(HttpStatus.CONFLICT, "Cette action n'est pas possible au statut actuel."),
    KYC_NOT_EDITABLE(HttpStatus.CONFLICT, "Votre dossier ne peut plus être modifié à ce stade."),
    RECEIPT_NOT_AVAILABLE(HttpStatus.CONFLICT, "Le reçu sera disponible une fois le transfert payé."),
    QUOTE_CHANGED(HttpStatus.CONFLICT, "Le montant à déposer a changé. Refaites une simulation."),
    CONFLICT(HttpStatus.CONFLICT, "La demande est en conflit avec l'état actuel des données."),
    KYC_INCOMPLETE(HttpStatus.UNPROCESSABLE_CONTENT, "Le dossier est incomplet."),
    SAME_COUNTRY(HttpStatus.UNPROCESSABLE_CONTENT, "Le pays de départ et le pays d'arrivée doivent être différents."),
    CORRIDOR_NOT_AVAILABLE(HttpStatus.UNPROCESSABLE_CONTENT, "Ce sens de transfert n'est pas disponible."),
    AMOUNT_OUT_OF_RANGE(HttpStatus.UNPROCESSABLE_CONTENT, "Le montant est en dehors des limites autorisées."),
    PAYOUT_METHOD_NOT_AVAILABLE(HttpStatus.UNPROCESSABLE_CONTENT, "Ce mode de réception n'est pas disponible."),
    REASON_REQUIRED(HttpStatus.UNPROCESSABLE_CONTENT, "Indiquez un motif."),
    IDEMPOTENCY_KEY_REUSED(HttpStatus.UNPROCESSABLE_CONTENT, "Cette clé a déjà servi pour une autre demande."),
    FILE_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "Le fichier dépasse la taille maximale autorisée."),
    UNSUPPORTED_FILE_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Formats acceptés : JPEG, PNG, PDF."),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Type de contenu de la requête non pris en charge."),
    TOO_MANY_ATTEMPTS(HttpStatus.TOO_MANY_REQUESTS, "Trop de tentatives. Réessayez plus tard."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Une erreur inattendue est survenue.");

    private final HttpStatus status;
    private final String defaultDetail;

    ErrorCode(HttpStatus status, String defaultDetail) {
        this.status = status;
        this.defaultDetail = defaultDetail;
    }

    public HttpStatus status() {
        return status;
    }

    public String defaultDetail() {
        return defaultDetail;
    }
}
