package com.ifrik.shared;

/** Motifs des décisions : obligatoires pour certaines actions, toujours nettoyés et bornés. */
public final class Reasons {

    public static final int MAX_LENGTH = 1000;

    private Reasons() {
    }

    public static String required(String reason) {
        String cleaned = optional(reason);
        if (cleaned == null) {
            throw new ApiException(ErrorCode.REASON_REQUIRED);
        }
        return cleaned;
    }

    public static String optional(String reason) {
        if (reason == null || reason.isBlank()) {
            return null;
        }
        String trimmed = reason.strip();
        if (trimmed.length() > MAX_LENGTH) {
            throw ApiException.validation("reason", "Le motif ne doit pas dépasser " + MAX_LENGTH + " caractères.");
        }
        return trimmed;
    }
}
