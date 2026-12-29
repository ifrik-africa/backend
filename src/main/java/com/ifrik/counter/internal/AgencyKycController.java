package com.ifrik.counter.internal;

import com.ifrik.kyc.CounterKyc;
import com.ifrik.kyc.KycFileView;
import com.ifrik.kyc.KycStatus;
import com.ifrik.kyc.KycSummaryView;
import com.ifrik.shared.Actor;
import com.ifrik.shared.PageResponse;
import com.ifrik.shared.Pagination;
import com.ifrik.shared.web.DecisionRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Décision KYC par un super partenaire habilité, sur les dossiers contrôlés par ses agents. */
@RestController
@RequestMapping("/api/v1/agency/kyc-files")
@Tag(name = "Super partenaire habilité : approbation KYC")
class AgencyKycController {

    private final KycApprovals approvals;
    private final CounterKyc kyc;

    AgencyKycController(KycApprovals approvals, CounterKyc kyc) {
        this.approvals = approvals;
        this.kyc = kyc;
    }

    @GetMapping
    @Operation(summary = "Dossiers contrôlés par mes agents ; par défaut du plus ancien soumis au plus récent")
    PageResponse<KycSummaryView> list(Actor actor, @RequestParam(required = false) List<KycStatus> status,
            Pageable pageable) {
        return kyc.search(approvals.scope(actor), status, Pagination.sanitize(pageable,
                Set.of("submittedAt", "createdAt", "lastName"), Sort.by(Sort.Order.asc("submittedAt"))));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Détail d'un dossier : données, pièces, contrôle de l'agent, historique")
    KycFileView get(Actor actor, @PathVariable UUID id) {
        return kyc.get(approvals.scope(actor), id);
    }

    @PostMapping("/{id}/validate")
    @Operation(summary = "Valider le dossier (SUBMITTED vers VALIDATED)")
    KycFileView validate(Actor actor, @PathVariable UUID id, @Valid @RequestBody DecisionRequest body) {
        return kyc.validate(actor, approvals.scope(actor), id, body.version());
    }

    @PostMapping("/{id}/request-complement")
    @Operation(summary = "Demander un complément, avec un motif")
    KycFileView requestComplement(Actor actor, @PathVariable UUID id, @Valid @RequestBody DecisionRequest body) {
        return kyc.requestComplement(actor, approvals.scope(actor), id, body.version(), body.reason());
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Rejeter le dossier (définitif), avec un motif")
    KycFileView reject(Actor actor, @PathVariable UUID id, @Valid @RequestBody DecisionRequest body) {
        return kyc.reject(actor, approvals.scope(actor), id, body.version(), body.reason());
    }
}
