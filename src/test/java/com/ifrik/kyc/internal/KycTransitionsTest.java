package com.ifrik.kyc.internal;

import static com.ifrik.kyc.KycStatus.COMPLEMENT_REQUESTED;
import static com.ifrik.kyc.KycStatus.DRAFT;
import static com.ifrik.kyc.KycStatus.REJECTED;
import static com.ifrik.kyc.KycStatus.SUBMITTED;
import static com.ifrik.kyc.KycStatus.VALIDATED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ifrik.kyc.KycStatus;
import com.ifrik.shared.ApiException;
import com.ifrik.shared.ErrorCode;
import com.ifrik.shared.Role;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Matrice du cycle KYC (ADR 0002) : le rejet est définitif, seul l'opérateur décide. */
class KycTransitionsTest {

    private record Key(KycStatus from, KycAction action, boolean staff) {
    }

    private static final Map<Key, KycStatus> EXPECTED = new HashMap<>();

    static {
        EXPECTED.put(new Key(DRAFT, KycAction.EDIT, false), DRAFT);
        EXPECTED.put(new Key(COMPLEMENT_REQUESTED, KycAction.EDIT, false), COMPLEMENT_REQUESTED);
        EXPECTED.put(new Key(DRAFT, KycAction.SUBMIT, false), SUBMITTED);
        EXPECTED.put(new Key(COMPLEMENT_REQUESTED, KycAction.SUBMIT, false), SUBMITTED);
        EXPECTED.put(new Key(SUBMITTED, KycAction.VALIDATE, true), VALIDATED);
        EXPECTED.put(new Key(SUBMITTED, KycAction.REQUEST_COMPLEMENT, true), COMPLEMENT_REQUESTED);
        EXPECTED.put(new Key(SUBMITTED, KycAction.REJECT, true), REJECTED);
    }

    @Test
    void everyStatusActionAndRoleFollowsTheTable() {
        for (KycStatus from : KycStatus.values()) {
            for (KycAction action : KycAction.values()) {
                for (Role role : Role.values()) {
                    KycStatus expected = EXPECTED.get(new Key(from, action, role.isStaff()));
                    if (expected != null) {
                        assertThat(KycTransitions.next(from, action, role)).as("%s %s %s", from, action, role)
                                .isEqualTo(expected);
                        continue;
                    }
                    ErrorCode code = action == KycAction.EDIT && !role.isStaff()
                            ? ErrorCode.KYC_NOT_EDITABLE
                            : ErrorCode.INVALID_STATUS_TRANSITION;
                    assertThatThrownBy(() -> KycTransitions.next(from, action, role))
                            .as("%s %s %s doit être refusé", from, action, role)
                            .isInstanceOf(ApiException.class)
                            .extracting(e -> ((ApiException) e).code()).isEqualTo(code);
                }
            }
        }
    }

    @Test
    void rejectionAndValidationAreFinal() {
        for (Role role : Role.values()) {
            assertThat(KycTransitions.allowedActions(REJECTED, role)).isEmpty();
            assertThat(KycTransitions.allowedActions(VALIDATED, role)).isEmpty();
        }
    }
}
