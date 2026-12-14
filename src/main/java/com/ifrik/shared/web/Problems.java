package com.ifrik.shared.web;

import com.ifrik.shared.ErrorCode;
import com.ifrik.shared.FieldIssue;
import java.util.List;
import java.util.Map;
import org.springframework.http.ProblemDetail;

/** Construction des réponses Problem Details (RFC 9457) avec la propriété {@code code}. */
public final class Problems {

    private Problems() {
    }

    public static ProblemDetail of(ErrorCode code, String detail, List<FieldIssue> errors, Map<String, Object> extra) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail == null ? code.defaultDetail() : detail);
        problem.setTitle(code.status().getReasonPhrase());
        problem.setProperty("code", code.name());
        if (errors != null && !errors.isEmpty()) {
            problem.setProperty("errors", errors);
        }
        if (extra != null) {
            extra.forEach(problem::setProperty);
        }
        return problem;
    }

    public static ProblemDetail of(ErrorCode code) {
        return of(code, null, List.of(), Map.of());
    }
}
