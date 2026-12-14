package com.ifrik.shared;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Erreur métier traduite en réponse Problem Details avec un {@link ErrorCode} stable. */
public class ApiException extends RuntimeException {

    private final ErrorCode code;
    private final List<FieldIssue> errors;
    private final Map<String, Object> properties = new LinkedHashMap<>();

    public ApiException(ErrorCode code) {
        this(code, code.defaultDetail(), List.of());
    }

    public ApiException(ErrorCode code, String detail) {
        this(code, detail, List.of());
    }

    public ApiException(ErrorCode code, String detail, List<FieldIssue> errors) {
        super(detail);
        this.code = code;
        this.errors = List.copyOf(errors);
    }

    public static ApiException notFound(String detail) {
        return new ApiException(ErrorCode.RESOURCE_NOT_FOUND, detail);
    }

    public static ApiException validation(String field, String message) {
        return new ApiException(ErrorCode.VALIDATION_ERROR, message, List.of(FieldIssue.invalid(field, message)));
    }

    public static ApiException validation(List<FieldIssue> issues) {
        return new ApiException(ErrorCode.VALIDATION_ERROR, ErrorCode.VALIDATION_ERROR.defaultDetail(), issues);
    }

    /** Ajoute une propriété à la réponse (par exemple le nouveau devis, ou le délai d'attente). */
    public ApiException with(String key, Object value) {
        properties.put(key, value);
        return this;
    }

    public ErrorCode code() {
        return code;
    }

    public List<FieldIssue> errors() {
        return errors;
    }

    public Map<String, Object> properties() {
        return properties;
    }
}
