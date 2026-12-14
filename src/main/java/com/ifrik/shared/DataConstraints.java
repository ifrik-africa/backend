package com.ifrik.shared;

import java.sql.SQLException;
import java.util.Locale;

/** Reconnaît la contrainte de base de données à l'origine d'une erreur d'intégrité. */
public final class DataConstraints {

    private DataConstraints() {
    }

    public static boolean isViolation(Throwable error, String constraintName) {
        String expected = constraintName.toLowerCase(Locale.ROOT);
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof org.hibernate.exception.ConstraintViolationException cve
                    && cve.getConstraintName() != null
                    && cve.getConstraintName().toLowerCase(Locale.ROOT).contains(expected)) {
                return true;
            }
            if (t instanceof SQLException sql && sql.getMessage() != null
                    && sql.getMessage().toLowerCase(Locale.ROOT).contains(expected)) {
                return true;
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return false;
    }
}
