package com.ifrik.agency.internal;

import com.ifrik.agency.AgencyService;
import com.ifrik.agency.AgencyView;
import com.ifrik.agency.UvRequestView;
import com.ifrik.ledger.UvOperationView;
import com.ifrik.shared.Actor;
import com.ifrik.shared.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Espace commun au super partenaire et à l'agent connectés : solde, relevé, demandes d'UV, commissions. */
@RestController
@RequestMapping("/api/v1/agency")
@Tag(name = "Mon agence (super partenaire, agent)")
class AgencyController {

    private final AgencyService agencies;

    AgencyController(AgencyService agencies) {
        this.agencies = agencies;
    }

    record UvRequestBody(@NotNull Long amountXaf, @Size(max = 100) String paymentReference) {
    }

    record AmountBody(@NotNull Long amountXaf) {
    }

    record SettingsBody(@NotNull Long lowBalanceThresholdXaf, @NotNull Long version) {
    }

    @GetMapping("/me")
    @Operation(summary = "Mon agence, son solde UV et ses commissions")
    AgencyView mine(Actor actor) {
        return agencies.mine(actor);
    }

    @PatchMapping("/me")
    @Operation(summary = "Régler le seuil d'alerte de solde bas (0 : pas d'alerte)")
    AgencyView settings(Actor actor, @Valid @RequestBody SettingsBody body) {
        return agencies.setLowBalanceThreshold(actor, body.lowBalanceThresholdXaf(), body.version());
    }

    @GetMapping("/uv-operations")
    @Operation(summary = "Relevé UV, du plus récent au plus ancien")
    PageResponse<UvOperationView> operations(Actor actor, Pageable pageable) {
        return agencies.myOperations(actor, AgencyPaging.unsorted(pageable));
    }

    @PostMapping("/uv-requests")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Demander des UV : à IFRIK pour un super partenaire, à son super partenaire pour un agent")
    UvRequestView requestUv(Actor actor, @Valid @RequestBody UvRequestBody body) {
        return agencies.requestUv(actor, body.amountXaf(), body.paymentReference());
    }

    @GetMapping("/uv-requests")
    @Operation(summary = "Mes demandes d'UV")
    PageResponse<UvRequestView> myRequests(Actor actor, Pageable pageable) {
        return agencies.myRequests(actor, AgencyPaging.newestFirst(pageable));
    }

    @PostMapping("/uv-returns")
    @Operation(summary = "Rendre des UV au niveau supérieur ; Idempotency-Key obligatoire")
    AgencyView returnUv(Actor actor, @Valid @RequestBody AmountBody body,
            @RequestHeader(name = "Idempotency-Key", required = false) String key) {
        return agencies.returnUv(actor, body.amountXaf(), key);
    }

    @GetMapping("/commissions")
    @Operation(summary = "Relevé des commissions gagnées et converties")
    PageResponse<UvOperationView> commissions(Actor actor, Pageable pageable) {
        return agencies.myCommissions(actor, AgencyPaging.unsorted(pageable));
    }

    @PostMapping("/commission-payouts")
    @Operation(summary = "Convertir des commissions en UV ; Idempotency-Key obligatoire")
    AgencyView payOut(Actor actor, @Valid @RequestBody AmountBody body,
            @RequestHeader(name = "Idempotency-Key", required = false) String key) {
        return agencies.payOutCommissions(actor, body.amountXaf(), key);
    }
}
