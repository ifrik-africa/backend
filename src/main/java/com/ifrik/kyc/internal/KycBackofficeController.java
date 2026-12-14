package com.ifrik.kyc.internal;

import com.ifrik.kyc.KycFileView;
import com.ifrik.kyc.KycSearch;
import com.ifrik.kyc.KycService;
import com.ifrik.kyc.KycStatus;
import com.ifrik.kyc.KycSummaryView;
import com.ifrik.shared.Actor;
import com.ifrik.shared.PageResponse;
import com.ifrik.shared.Pagination;
import com.ifrik.shared.web.DecisionRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Revue des dossiers KYC par l'opérateur (écran B03). */
@RestController
@RequestMapping("/api/v1/backoffice/kyc-files")
@Tag(name = "Back-office : KYC")
class KycBackofficeController {

    private static final Sort DEFAULT_SORT = Sort.by(Sort.Order.asc("submittedAt").nullsLast(),
            Sort.Order.asc("createdAt"));

    private final KycService kyc;

    KycBackofficeController(KycService kyc) {
        this.kyc = kyc;
    }

    @GetMapping
    @Operation(summary = "Liste des dossiers ; par défaut du plus ancien soumis au plus récent")
    PageResponse<KycSummaryView> list(@RequestParam(required = false) List<KycStatus> status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, Pageable pageable) {
        return kyc.search(new KycSearch(status, from, to, q),
                Pagination.sanitize(pageable, Set.of("submittedAt", "createdAt", "updatedAt", "lastName"), DEFAULT_SORT));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Détail d'un dossier : données, pièces, consentements, historique, actions possibles")
    KycFileView get(@PathVariable UUID id) {
        return kyc.getForStaff(id);
    }

    @PostMapping("/{id}/validate")
    @Operation(summary = "Valider le dossier (SUBMITTED vers VALIDATED)")
    KycFileView validate(Actor actor, @PathVariable UUID id, @Valid @RequestBody DecisionRequest request) {
        return kyc.validate(actor, id, request.version());
    }

    @PostMapping("/{id}/request-complement")
    @Operation(summary = "Demander un complément, avec un motif visible du client")
    KycFileView requestComplement(Actor actor, @PathVariable UUID id, @Valid @RequestBody DecisionRequest request) {
        return kyc.requestComplement(actor, id, request.version(), request.reason());
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Rejeter le dossier (définitif), avec un motif visible du client")
    KycFileView reject(Actor actor, @PathVariable UUID id, @Valid @RequestBody DecisionRequest request) {
        return kyc.reject(actor, id, request.version(), request.reason());
    }
}
