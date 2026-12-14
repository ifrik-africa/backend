package com.ifrik.transfer.internal;

import static com.ifrik.transfer.TransferStatus.DEPOSIT_CONFIRMED;
import static com.ifrik.transfer.TransferStatus.DEPOSIT_TO_COMPLETE;
import static com.ifrik.transfer.TransferStatus.PENDING_DEPOSIT;
import static com.ifrik.transfer.TransferStatus.PROCESSING;
import static com.ifrik.transfer.TransferStatus.PROOF_SUBMITTED;

import com.ifrik.shared.ApiException;
import com.ifrik.shared.ErrorCode;
import com.ifrik.shared.Role;
import com.ifrik.transfer.TransferStatus;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Table des transitions du transfert (ADR 0002, « Cycle du transfert »). Toute combinaison absente est refusée avec
 * INVALID_STATUS_TRANSITION. Les actions de l'opérateur sont aussi ouvertes à l'admin.
 */
final class TransferTransitions {

    private record Rule(TransferStatus from, TransferAction action, boolean staff, TransferStatus to) {
    }

    private static final List<Rule> RULES = buildRules();

    private TransferTransitions() {
    }

    private static List<Rule> buildRules() {
        List<Rule> rules = new ArrayList<>();
        rules.add(new Rule(PENDING_DEPOSIT, TransferAction.SUBMIT_PROOF, false, PROOF_SUBMITTED));
        rules.add(new Rule(DEPOSIT_TO_COMPLETE, TransferAction.SUBMIT_PROOF, false, PROOF_SUBMITTED));
        rules.add(new Rule(PROOF_SUBMITTED, TransferAction.CONFIRM_DEPOSIT, true, DEPOSIT_CONFIRMED));
        rules.add(new Rule(PROOF_SUBMITTED, TransferAction.REJECT_DEPOSIT, true, DEPOSIT_TO_COMPLETE));
        rules.add(new Rule(DEPOSIT_CONFIRMED, TransferAction.START_PROCESSING, true, PROCESSING));
        rules.add(new Rule(PROCESSING, TransferAction.MARK_PAID, true, TransferStatus.PAID));
        rules.add(new Rule(PENDING_DEPOSIT, TransferAction.CANCEL, false, TransferStatus.CANCELLED));
        for (TransferStatus from : List.of(PENDING_DEPOSIT, PROOF_SUBMITTED, DEPOSIT_TO_COMPLETE, DEPOSIT_CONFIRMED)) {
            rules.add(new Rule(from, TransferAction.CANCEL, true, TransferStatus.CANCELLED));
        }
        for (TransferStatus from : TransferStatus.values()) {
            if (!from.isFinal()) {
                rules.add(new Rule(from, TransferAction.REJECT, true, TransferStatus.REJECTED));
            }
        }
        return List.copyOf(rules);
    }

    static TransferStatus next(TransferStatus from, TransferAction action, Role role) {
        boolean staff = role.isStaff();
        return RULES.stream()
                .filter(r -> r.from() == from && r.action() == action && r.staff() == staff)
                .map(Rule::to)
                .findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_STATUS_TRANSITION));
    }

    static boolean allowed(TransferStatus from, TransferAction action, Role role) {
        boolean staff = role.isStaff();
        return RULES.stream().anyMatch(r -> r.from() == from && r.action() == action && r.staff() == staff);
    }

    static List<String> allowedActions(TransferStatus from, Role role) {
        boolean staff = role.isStaff();
        Set<String> actions = new LinkedHashSet<>();
        RULES.stream().filter(r -> r.from() == from && r.staff() == staff).forEach(r -> actions.add(r.action().name()));
        return List.copyOf(actions);
    }

    /**
     * Remboursement à prévoir (simulé) : annulation par l'opérateur depuis DEPOSIT_CONFIRMED, ou rejet depuis
     * DEPOSIT_CONFIRMED ou PROCESSING, c'est à dire après confirmation des fonds.
     */
    static boolean refundRequired(TransferStatus from, TransferAction action) {
        return switch (action) {
            case CANCEL -> from == DEPOSIT_CONFIRMED;
            case REJECT -> from == DEPOSIT_CONFIRMED || from == PROCESSING;
            default -> false;
        };
    }
}
