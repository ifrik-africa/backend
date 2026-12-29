package com.ifrik.counter.internal;

import com.ifrik.agency.AgencyAccess;
import com.ifrik.document.FileAccessRule;
import com.ifrik.document.FilePurpose;
import com.ifrik.document.StoredFileRef;
import com.ifrik.kyc.CounterKyc;
import com.ifrik.shared.Actor;
import com.ifrik.shared.ApiException;
import com.ifrik.shared.ErrorCode;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Dossiers et pièces KYC ouverts à un super partenaire habilité par IFRIK (KYC_APPROVAL). */
@Component
class KycApprovals implements FileAccessRule {

    private final AgencyAccess access;
    private final CounterKyc kyc;

    KycApprovals(AgencyAccess access, CounterKyc kyc) {
        this.access = access;
        this.kyc = kyc;
    }

    Set<UUID> scope(Actor actor) {
        Set<UUID> agencies = access.kycApprovalScope(actor);
        if (agencies.isEmpty()) {
            throw new ApiException(ErrorCode.AGENCY_NOT_AUTHORIZED,
                    "IFRIK n'a pas habilité votre agence à décider des dossiers KYC.");
        }
        return agencies;
    }

    /** L'agent qui a joint une pièce ne peut pas la rouvrir. */
    @Override
    public boolean canRead(Actor actor, StoredFileRef file) {
        return actor.role().isAgency() && file.purpose() == FilePurpose.KYC_DOCUMENT
                && kyc.isReviewable(access.kycApprovalScope(actor), file.id());
    }
}
