package com.ifrik.transfer.internal;

import static com.ifrik.transfer.TransferStatus.CANCELLED;
import static com.ifrik.transfer.TransferStatus.DEPOSIT_CONFIRMED;
import static com.ifrik.transfer.TransferStatus.DEPOSIT_TO_COMPLETE;
import static com.ifrik.transfer.TransferStatus.PAID;
import static com.ifrik.transfer.TransferStatus.PENDING_DEPOSIT;
import static com.ifrik.transfer.TransferStatus.PROCESSING;
import static com.ifrik.transfer.TransferStatus.PROOF_SUBMITTED;
import static com.ifrik.transfer.TransferStatus.REJECTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ifrik.shared.ApiException;
import com.ifrik.shared.ErrorCode;
import com.ifrik.shared.Role;
import com.ifrik.transfer.TransferStatus;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Matrice complète : chaque statut croisé avec chaque action et chaque rôle (ADR 0002, AC-10 et AC-12). */
class TransferTransitionsTest {

    private record Key(TransferStatus from, TransferAction action, boolean staff) {
    }

    /** Table attendue, recopiée de l'ADR 0002 « Cycle du transfert ». */
    private static final Map<Key, TransferStatus> EXPECTED = new HashMap<>();

    static {
        allow(PENDING_DEPOSIT, TransferAction.SUBMIT_PROOF, false, PROOF_SUBMITTED);
        allow(DEPOSIT_TO_COMPLETE, TransferAction.SUBMIT_PROOF, false, PROOF_SUBMITTED);
        allow(PROOF_SUBMITTED, TransferAction.CONFIRM_DEPOSIT, true, DEPOSIT_CONFIRMED);
        allow(PROOF_SUBMITTED, TransferAction.REJECT_DEPOSIT, true, DEPOSIT_TO_COMPLETE);
        allow(DEPOSIT_CONFIRMED, TransferAction.START_PROCESSING, true, PROCESSING);
        allow(PROCESSING, TransferAction.MARK_PAID, true, PAID);
        allow(PENDING_DEPOSIT, TransferAction.CANCEL, false, CANCELLED);
        for (TransferStatus s : new TransferStatus[] {PENDING_DEPOSIT, PROOF_SUBMITTED, DEPOSIT_TO_COMPLETE,
                DEPOSIT_CONFIRMED}) {
            allow(s, TransferAction.CANCEL, true, CANCELLED);
        }
        for (TransferStatus s : new TransferStatus[] {PENDING_DEPOSIT, PROOF_SUBMITTED, DEPOSIT_TO_COMPLETE,
                DEPOSIT_CONFIRMED, PROCESSING}) {
            allow(s, TransferAction.REJECT, true, REJECTED);
        }
    }

    private static void allow(TransferStatus from, TransferAction action, boolean staff, TransferStatus to) {
        EXPECTED.put(new Key(from, action, staff), to);
    }

    @Test
    void everyStatusActionAndRoleFollowsTheTable() {
        int checked = 0;
        for (TransferStatus from : TransferStatus.values()) {
            for (TransferAction action : TransferAction.values()) {
                for (Role role : Role.values()) {
                    TransferStatus expected = EXPECTED.get(new Key(from, action, role.isStaff()));
                    if (expected == null) {
                        assertThatThrownBy(() -> TransferTransitions.next(from, action, role))
                                .as("%s %s par %s doit être refusé", from, action, role)
                                .isInstanceOf(ApiException.class)
                                .extracting(e -> ((ApiException) e).code())
                                .isEqualTo(ErrorCode.INVALID_STATUS_TRANSITION);
                        assertThat(TransferTransitions.allowed(from, action, role)).isFalse();
                    } else {
                        assertThat(TransferTransitions.next(from, action, role))
                                .as("%s %s par %s", from, action, role).isEqualTo(expected);
                        assertThat(TransferTransitions.allowed(from, action, role)).isTrue();
                    }
                    checked++;
                }
            }
        }
        assertThat(checked).isEqualTo(TransferStatus.values().length * TransferAction.values().length * 3);
    }

    @Test
    void finalStatusesAllowNothing() {
        for (TransferStatus finalStatus : new TransferStatus[] {PAID, CANCELLED, REJECTED}) {
            for (Role role : Role.values()) {
                assertThat(TransferTransitions.allowedActions(finalStatus, role)).isEmpty();
            }
        }
    }

    @Test
    void refundIsRequiredOnlyAfterFundsWereConfirmed() {
        for (TransferStatus from : TransferStatus.values()) {
            assertThat(TransferTransitions.refundRequired(from, TransferAction.CANCEL))
                    .as("annulation depuis %s", from).isEqualTo(from == DEPOSIT_CONFIRMED);
            assertThat(TransferTransitions.refundRequired(from, TransferAction.REJECT))
                    .as("rejet depuis %s", from).isEqualTo(from == DEPOSIT_CONFIRMED || from == PROCESSING);
        }
    }

    @Test
    void clientActionsAreListedForTheScreen() {
        assertThat(TransferTransitions.allowedActions(PENDING_DEPOSIT, Role.CLIENT))
                .containsExactlyInAnyOrder("SUBMIT_PROOF", "CANCEL");
        assertThat(TransferTransitions.allowedActions(PROOF_SUBMITTED, Role.OPERATOR))
                .containsExactlyInAnyOrder("CONFIRM_DEPOSIT", "REJECT_DEPOSIT", "CANCEL", "REJECT");
    }
}
