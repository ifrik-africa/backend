package com.ifrik.counter.internal;

import com.ifrik.collection.Quote;
import com.ifrik.shared.Actor;
import com.ifrik.shared.PageResponse;
import com.ifrik.shared.Pagination;
import com.ifrik.transfer.CounterRequestView;
import com.ifrik.transfer.CreationResult;
import com.ifrik.transfer.NewTransfer;
import com.ifrik.transfer.TransferStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Demandes de transfert saisies au guichet : devis, enregistrement, suivi et impression. */
@RestController
@RequestMapping("/api/v1/agent/transfer-requests")
@Tag(name = "Agent : demandes de transfert")
class AgentTransferRequestController {

    private final CounterRequests requests;

    AgentTransferRequestController(CounterRequests requests) {
        this.requests = requests;
    }

    record QuoteBody(@NotNull UUID clientId, String originCountry, String destinationCountry, Long amountXaf) {
    }

    record NewRequestBody(@NotNull UUID clientId, String originCountry, String destinationCountry, Long amountXaf,
            Long expectedTotalXaf, String purpose, NewTransfer.Beneficiary beneficiary) {
    }

    @PostMapping("/quote")
    @Operation(summary = "Frais et total à montrer au client avant d'enregistrer ; ne crée rien")
    Quote quote(Actor actor, @Valid @RequestBody QuoteBody body) {
        return requests.quote(actor, body.clientId(), body.originCountry(), body.destinationCountry(),
                body.amountXaf());
    }

    @PostMapping
    @Operation(summary = "Enregistrer la demande (émise, non encaissée) et lui attribuer sa référence. Idempotency-Key conseillé")
    ResponseEntity<CounterRequestView> create(Actor actor, @Valid @RequestBody NewRequestBody body,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey) {
        CreationResult<CounterRequestView> result = requests.create(actor, body.clientId(),
                new NewTransfer(body.originCountry(), body.destinationCountry(), body.amountXaf(),
                        body.expectedTotalXaf(), body.purpose(), body.beneficiary()), idempotencyKey);
        return ResponseEntity.status(result.created() ? 201 : 200).body(result.value());
    }

    @GetMapping
    @Operation(summary = "Demandes saisies ou encaissées par mon agence ; q : référence, ou nom ou téléphone du client")
    PageResponse<CounterRequestView> list(Actor actor, @RequestParam(required = false) String q,
            @RequestParam(required = false) UUID clientId, @RequestParam(required = false) List<TransferStatus> status,
            Pageable pageable) {
        return requests.search(actor, clientId, status, q, Pagination.sanitize(pageable,
                Set.of("createdAt", "reference", "amountXaf"), Sort.by(Sort.Order.desc("createdAt"))));
    }

    @GetMapping("/{reference}")
    @Operation(summary = "Retrouver une demande et son statut")
    CounterRequestView get(Actor actor, @PathVariable String reference) {
        return requests.get(actor, reference);
    }

    /** POST et non GET : chaque impression est tracée, et la deuxième n'est plus un original. */
    @PostMapping("/{reference}/form")
    @Operation(summary = "Imprimer la demande (PDF A4) ; à partir de la deuxième fois, avec la mention DUPLICATA")
    ResponseEntity<byte[]> print(Actor actor, @PathVariable String reference) {
        CounterRequests.Printed form = requests.print(actor, reference);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(form.fileName(), StandardCharsets.UTF_8).build().toString())
                .body(form.pdf());
    }
}
