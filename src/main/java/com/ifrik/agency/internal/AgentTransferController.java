package com.ifrik.agency.internal;

import com.ifrik.agency.AgencyService;
import com.ifrik.shared.Actor;
import com.ifrik.transfer.AgencyTransferView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Transferts IFRIK encaissés et payés au guichet de l'agent. */
@RestController
@RequestMapping("/api/v1/agent/transfers")
@Tag(name = "Agent : transferts au guichet")
class AgentTransferController {

    private final AgencyService agencies;

    AgentTransferController(AgencyService agencies) {
        this.agencies = agencies;
    }

    record CashInBody(@NotNull Long version, @NotNull Long receivedXaf) {
    }

    record CashOutBody(@NotNull Long version, @NotBlank @Size(max = 20) String pickupCode) {
    }

    @GetMapping("/{reference}")
    @Operation(summary = "Retrouver un transfert à encaisser ou à payer dans mon pays")
    AgencyTransferView find(Actor actor, @PathVariable String reference) {
        return agencies.findTransfer(actor, reference);
    }

    @PostMapping("/{reference}/cash-in")
    @Operation(summary = "Agence habilitée : confirmer le montant réellement reçu (total avec frais) ; UV débités, dépôt confirmé")
    AgencyTransferView cashIn(Actor actor, @PathVariable String reference, @Valid @RequestBody CashInBody body) {
        return agencies.cashIn(actor, reference, body.version(), body.receivedXaf());
    }

    @PostMapping("/{reference}/cash-out")
    @Operation(summary = "Retrait : code secret vérifié, espèces remises, UV crédités, transfert payé")
    AgencyTransferView cashOut(Actor actor, @PathVariable String reference, @Valid @RequestBody CashOutBody body) {
        return agencies.cashOut(actor, reference, body.version(), body.pickupCode());
    }
}
