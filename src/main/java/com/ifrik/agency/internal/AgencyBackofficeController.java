package com.ifrik.agency.internal;

import com.ifrik.agency.AgencyPermission;
import com.ifrik.agency.AgencyService;
import com.ifrik.agency.AgencyStatus;
import com.ifrik.agency.AgencyType;
import com.ifrik.agency.AgencyView;
import com.ifrik.agency.NewAgency;
import com.ifrik.agency.UvPosition;
import com.ifrik.agency.UvRequestStatus;
import com.ifrik.agency.UvRequestView;
import com.ifrik.ledger.UvOperationView;
import com.ifrik.shared.Actor;
import com.ifrik.shared.PageResponse;
import com.ifrik.shared.Pagination;
import com.ifrik.shared.web.DecisionRequest;
import com.ifrik.shared.web.VersionRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Réseau vu par IFRIK : ventes d'UV aux super partenaires (opérateur), leur création et suspension (admin). */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Back-office : super partenaires et UV")
class AgencyBackofficeController {

    private final AgencyService agencies;

    AgencyBackofficeController(AgencyService agencies) {
        this.agencies = agencies;
    }

    record NewSuperPartner(@NotBlank @Size(min = 2, max = 2) String country, @NotNull @Valid NewAgency agency) {
    }

    record StatusBody(@NotNull AgencyStatus status, @NotNull Long version) {
    }

    record PermissionsBody(@NotNull Set<@NotNull AgencyPermission> permissions, @NotNull Long version) {
    }

    record IssueBody(@NotNull Long amountXaf, @NotBlank @Size(max = 100) String paymentReference) {
    }

    @GetMapping("/backoffice/agencies")
    @Operation(summary = "Super partenaires et agents avec leurs soldes (les agents en lecture seule)")
    PageResponse<AgencyView> list(@RequestParam(required = false) AgencyType type,
            @RequestParam(required = false) AgencyStatus status,
            @RequestParam(required = false) UUID superPartnerId, @RequestParam(required = false) String country,
            Pageable pageable) {
        return agencies.search(type, status, superPartnerId, country,
                Pagination.sanitize(pageable, Set.of("code", "name", "createdAt"), Sort.by("code")));
    }

    @GetMapping("/backoffice/agencies/{id}")
    @Operation(summary = "Détail d'une agence")
    AgencyView get(@PathVariable UUID id) {
        return agencies.get(id);
    }

    @GetMapping("/backoffice/agencies/{id}/uv-operations")
    @Operation(summary = "Relevé UV d'une agence")
    PageResponse<UvOperationView> operations(@PathVariable UUID id, Pageable pageable) {
        return agencies.operations(id, AgencyPaging.unsorted(pageable));
    }

    @GetMapping("/backoffice/uv-position")
    @Operation(summary = "UV en circulation : agences, commissions, portefeuilles")
    UvPosition position() {
        return agencies.position();
    }

    @PostMapping("/backoffice/super-partners/{id}/uv-issues")
    @Operation(summary = "Vendre des UV à un super partenaire contre son versement ; Idempotency-Key obligatoire")
    AgencyView issue(Actor actor, @PathVariable UUID id, @Valid @RequestBody IssueBody body,
            @RequestHeader(name = "Idempotency-Key", required = false) String key) {
        return agencies.issue(actor, id, body.amountXaf(), body.paymentReference(), key);
    }

    @GetMapping("/backoffice/uv-requests")
    @Operation(summary = "Demandes d'UV des super partenaires, de la plus ancienne à la plus récente")
    PageResponse<UvRequestView> requests(@RequestParam(required = false) UvRequestStatus status, Pageable pageable) {
        return agencies.superPartnerRequests(status, AgencyPaging.oldestFirst(pageable));
    }

    @PostMapping("/backoffice/uv-requests/{id}/approve")
    @Operation(summary = "Accepter après contrôle du versement : IFRIK émet les UV")
    UvRequestView approve(Actor actor, @PathVariable UUID id, @Valid @RequestBody VersionRequest body) {
        return agencies.approve(actor, id, body.version());
    }

    @PostMapping("/backoffice/uv-requests/{id}/reject")
    @Operation(summary = "Refuser la demande, motif obligatoire")
    UvRequestView reject(Actor actor, @PathVariable UUID id, @Valid @RequestBody DecisionRequest body) {
        return agencies.reject(actor, id, body.version(), body.reason());
    }

    @PostMapping("/admin/super-partners")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Créer un super partenaire et le compte de son responsable")
    AgencyView create(Actor actor, @Valid @RequestBody NewSuperPartner body) {
        return agencies.createSuperPartner(actor, body.country(), body.agency());
    }

    @PatchMapping("/admin/super-partners/{id}")
    @Operation(summary = "Suspendre ou réactiver un super partenaire ; ses agents sont bloqués avec lui")
    AgencyView setStatus(Actor actor, @PathVariable UUID id, @Valid @RequestBody StatusBody body) {
        return agencies.setSuperPartnerStatus(actor, id, body.status(), body.version());
    }

    @PutMapping("/admin/agencies/{id}/permissions")
    @Operation(summary = "Définir les habilitations d'une agence : KYC_APPROVAL (super partenaire), CASH_COLLECTION (agent)")
    AgencyView setPermissions(Actor actor, @PathVariable UUID id, @Valid @RequestBody PermissionsBody body) {
        return agencies.setPermissions(actor, id, body.permissions(), body.version());
    }
}
