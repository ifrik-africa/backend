package com.ifrik.kyc.internal;

import com.ifrik.kyc.KycStatus;
import com.ifrik.shared.ApiException;
import com.ifrik.shared.ErrorCode;
import com.ifrik.shared.Role;
import java.util.List;

/**
 * Table des transitions du dossier KYC (ADR 0002, « Cycle du dossier KYC »). Toute combinaison absente est refusée.
 * Les actions de l'opérateur sont aussi ouvertes à l'admin.
 */
final class KycTransitions {

    private record Rule(KycStatus from, KycAction action, boolean staff, KycStatus to) {
    }

    private static final List<Rule> RULES = List.of(
            new Rule(KycStatus.DRAFT, KycAction.EDIT, false, KycStatus.DRAFT),
            new Rule(KycStatus.COMPLEMENT_REQUESTED, KycAction.EDIT, false, KycStatus.COMPLEMENT_REQUESTED),
            new Rule(KycStatus.DRAFT, KycAction.SUBMIT, false, KycStatus.SUBMITTED),
            new Rule(KycStatus.COMPLEMENT_REQUESTED, KycAction.SUBMIT, false, KycStatus.SUBMITTED),
            new Rule(KycStatus.SUBMITTED, KycAction.VALIDATE, true, KycStatus.VALIDATED),
            new Rule(KycStatus.SUBMITTED, KycAction.REQUEST_COMPLEMENT, true, KycStatus.COMPLEMENT_REQUESTED),
            new Rule(KycStatus.SUBMITTED, KycAction.REJECT, true, KycStatus.REJECTED));

    private KycTransitions() {
    }

    static KycStatus next(KycStatus from, KycAction action, Role role) {
        return next(from, action, role.isStaff());
    }

    /** {@code staff} : celui qui décide (IFRIK ou une agence habilitée), sinon celui qui remplit le dossier. */
    static KycStatus next(KycStatus from, KycAction action, boolean staff) {
        return RULES.stream()
                .filter(r -> r.from() == from && r.action() == action && r.staff() == staff)
                .map(Rule::to)
                .findFirst()
                .orElseThrow(() -> action == KycAction.EDIT && !staff
                        ? new ApiException(ErrorCode.KYC_NOT_EDITABLE)
                        : new ApiException(ErrorCode.INVALID_STATUS_TRANSITION));
    }

    static boolean allowed(KycStatus from, KycAction action, Role role) {
        boolean staff = role.isStaff();
        return RULES.stream().anyMatch(r -> r.from() == from && r.action() == action && r.staff() == staff);
    }

    static List<String> allowedActions(KycStatus from, Role role) {
        boolean staff = role.isStaff();
        return RULES.stream().filter(r -> r.from() == from && r.staff() == staff).map(r -> r.action().name()).toList();
    }
}
