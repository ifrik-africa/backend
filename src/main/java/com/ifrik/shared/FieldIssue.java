package com.ifrik.shared;

/** Un problème sur un champ précis, renvoyé dans la liste {@code errors} d'une erreur. */
public record FieldIssue(String field, String code, String message) {

    public static FieldIssue required(String field) {
        return new FieldIssue(field, "REQUIRED", "Ce champ est obligatoire.");
    }

    public static FieldIssue invalid(String field, String message) {
        return new FieldIssue(field, "INVALID", message);
    }
}
