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

    private record Key(TransferStatus from, TransferAction action, Side side) {
    }

    private enum Side {
        CLIENT,
        STAFF,
        AGENT,
        NONE
    }

    private static Side side(Role role) {
        return switch (role) {
            case CLIENT -> Side.CLIENT;
            case OPERATOR, ADMIN -> Side.STAFF;
            case AGENT -> Side.AGENT;
            case SUPER_PARTNER -> Side.NONE;
        };
    }

    /** Table attendue, recopiée de l'ADR 0002 « Cycle du transfert ». */
    private static final Map<Key, TransferStatus> EXPECTED = new HashMap<>();

    static {
        allow(PENDING_DEPOSIT, TransferAction.SUBMIT_PROOF, Side.CLIENT, PROOF_SUBMITTED);
        allow(DEPOSIT_TO_COMPLETE, TransferAction.SUBMIT_PROOF, Side.CLIENT, PROOF_SUBMITTED);
        allow(PROOF_SUBMITTED, TransferAction.CONFIRM_DEPOSIT, Side.STAFF, DEPOSIT_CONFIRMED);
        allow(PROOF_SUBMITTED, TransferAction.REJECT_DEPOSIT, Side.STAFF, DEPOSIT_TO_COMPLETE);
        allow(DEPOSIT_CONFIRMED, TransferAction.START_PROCESSING, Side.STAFF, PROCESSING);
        allow(PROCESSING, TransferAction.MARK_PAID, Side.STAFF, PAID);
        allow(PENDING_DEPOSIT, TransferAction.AGENCY_CASH_IN, Side.AGENT, DEPOSIT_CONFIRMED);
        allow(DEPOSIT_TO_COMPLETE, TransferAction.AGENCY_CASH_IN, Side.AGENT, DEPOSIT_CONFIRMED);
        allow(PROCESSING, TransferAction.AGENCY_CASH_OUT, Side.AGENT, PAID);
        allow(PENDING_DEPOSIT, TransferAction.WALLET_PAY, Side.CLIENT, DEPOSIT_CONFIRMED);
        allow(DEPOSIT_TO_COMPLETE, TransferAction.WALLET_PAY, Side.CLIENT, DEPOSIT_CONFIRMED);
        allow(PENDING_DEPOSIT, TransferAction.CANCEL, Side.CLIENT, CANCELLED);
        for (TransferStatus s : new TransferStatus[] {PENDING_DEPOSIT, PROOF_SUBMITTED, DEPOSIT_TO_COMPLETE,
                DEPOSIT_CONFIRMED}) {
            allow(s, TransferAction.CANCEL, Side.STAFF, CANCELLED);
        }
        for (TransferStatus s : new TransferStatus[] {PENDING_DEPOSIT, PROOF_SUBMITTED, DEPOSIT_TO_COMPLETE,
                DEPOSIT_CONFIRMED, PROCESSING}) {
            allow(s, TransferAction.REJECT, Side.STAFF, REJECTED);
        }
    }

    private static void allow(TransferStatus from, TransferAction action, Side side, TransferStatus to) {
        EXPECTED.put(new Key(from, action, side), to);
    }

    @Test
    void everyStatusActionAndRoleFollowsTheTable() {
        int checked = 0;
        for (TransferStatus from : TransferStatus.values()) {
            for (TransferAction action : TransferAction.values()) {
                for (Role role : Role.values()) {
                    TransferStatus expected = EXPECTED.get(new Key(from, action, side(role)));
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
        assertThat(checked).isEqualTo(TransferStatus.values().length * TransferAction.values().length * Role.values().length);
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
                .containsExactlyInAnyOrder("SUBMIT_PROOF", "WALLET_PAY", "CANCEL");
        assertThat(TransferTransitions.allowedActions(PROOF_SUBMITTED, Role.OPERATOR))
                .containsExactlyInAnyOrder("CONFIRM_DEPOSIT", "REJECT_DEPOSIT", "CANCEL", "REJECT");
    }
}
