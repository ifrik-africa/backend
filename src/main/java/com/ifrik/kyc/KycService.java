package com.ifrik.kyc;

import com.ifrik.shared.Actor;
import com.ifrik.shared.PageResponse;
import java.util.UUID;
import org.springframework.data.domain.Pageable;

/** Actions sur le dossier KYC : celles du client sur son propre dossier, puis celles de l'opérateur. */
public interface KycService {

    KycFileView getMine(Actor actor);

    KycFileView saveDraft(Actor actor, KycDraft draft);

    KycFileView uploadDocument(Actor actor, KycSide side, String originalName, byte[] content);

    KycFileView removeDocument(Actor actor, UUID documentId);

    KycFileView submit(Actor actor, Long version);

    PageResponse<KycSummaryView> search(KycSearch search, Pageable pageable);

    KycFileView getForStaff(UUID kycFileId);

    KycFileView validate(Actor actor, UUID kycFileId, Long version);

    KycFileView requestComplement(Actor actor, UUID kycFileId, Long version, String reason);

    KycFileView reject(Actor actor, UUID kycFileId, Long version, String reason);
}
