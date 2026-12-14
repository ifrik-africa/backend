package com.ifrik.shared;

/**
 * Contrôle de concurrence : une action qui change un statut exige la version lue par l'appelant (ADR 0001).
 * Le verrou optimiste JPA protège ensuite la fenêtre entre la lecture et l'écriture.
 */
public final class Versions {

    private Versions() {
    }

    public static void check(Long expected, Long actual) {
        if (expected == null) {
            throw ApiException.validation("version", "La version de la ressource est obligatoire.");
        }
        if (actual == null || expected.longValue() != actual.longValue()) {
            throw new ApiException(ErrorCode.VERSION_CONFLICT);
        }
    }
}
