package com.ifrik.agency.internal;

import com.ifrik.agency.AgencyService;
import com.ifrik.agency.AgencyStatus;
import com.ifrik.agency.AgencyView;
import com.ifrik.agency.NewAgency;
import com.ifrik.agency.UvRequestStatus;
import com.ifrik.agency.UvRequestView;
import com.ifrik.ledger.UvOperationView;
import com.ifrik.shared.Actor;
import com.ifrik.shared.PageResponse;
import com.ifrik.shared.web.DecisionRequest;
import com.ifrik.shared.web.VersionRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Le super partenaire gère seul ses agents : création, suspension, UV. */
@RestController
@RequestMapping("/api/v1/super-partner")
@Tag(name = "Super partenaire : mes agents")
class SuperPartnerController {

    private final AgencyService agencies;

    SuperPartnerController(AgencyService agencies) {
        this.agencies = agencies;
    }

    record SupplyBody(@NotNull UUID agentId, @NotNull Long amountXaf, @Size(max = 100) String paymentReference) {
    }

    record StatusBody(@NotNull AgencyStatus status, @NotNull Long version) {
    }

    @PostMapping("/agents")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Créer un agent et le compte de son responsable, dans mon pays")
    AgencyView createAgent(Actor actor, @Valid @RequestBody NewAgency body) {
        return agencies.createAgent(actor, body);
    }

    @GetMapping("/agents")
    @Operation(summary = "Mes agents avec leurs soldes")
    List<AgencyView> agents(Actor actor) {
        return agencies.myAgents(actor);
    }

    @GetMapping("/agents/{id}")
    @Operation(summary = "Détail d'un de mes agents")
    AgencyView agent(Actor actor, @PathVariable UUID id) {
        return agencies.myAgent(actor, id);
    }

    @PatchMapping("/agents/{id}")
    @Operation(summary = "Suspendre ou réactiver un de mes agents")
    AgencyView setStatus(Actor actor, @PathVariable UUID id, @Valid @RequestBody StatusBody body) {
        return agencies.setAgentStatus(actor, id, body.status(), body.version());
    }

    @GetMapping("/agents/{id}/uv-operations")
    @Operation(summary = "Relevé UV d'un de mes agents")
    PageResponse<UvOperationView> operations(Actor actor, @PathVariable UUID id, Pageable pageable) {
        return agencies.agentOperations(actor, id, AgencyPaging.unsorted(pageable));
    }

    @PostMapping("/uv-supplies")
    @Operation(summary = "Donner des UV à un de mes agents ; Idempotency-Key obligatoire")
    AgencyView supply(Actor actor, @Valid @RequestBody SupplyBody body,
            @RequestHeader(name = "Idempotency-Key", required = false) String key) {
        return agencies.supply(actor, body.agentId(), body.amountXaf(), body.paymentReference(), key);
    }

    @GetMapping("/uv-requests")
    @Operation(summary = "Demandes d'UV de mes agents")
    PageResponse<UvRequestView> requests(Actor actor, @RequestParam(required = false) UvRequestStatus status,
            Pageable pageable) {
        return agencies.agentRequests(actor, status, AgencyPaging.oldestFirst(pageable));
    }

    @PostMapping("/uv-requests/{id}/approve")
    @Operation(summary = "Accepter la demande : les UV passent de mon compte à celui de l'agent")
    UvRequestView approve(Actor actor, @PathVariable UUID id, @Valid @RequestBody VersionRequest body) {
        return agencies.approve(actor, id, body.version());
    }

    @PostMapping("/uv-requests/{id}/reject")
    @Operation(summary = "Refuser la demande, motif obligatoire")
    UvRequestView reject(Actor actor, @PathVariable UUID id, @Valid @RequestBody DecisionRequest body) {
        return agencies.reject(actor, id, body.version(), body.reason());
    }
}
