package com.ifrik.transfer.internal;

import com.ifrik.collection.Quote;
import com.ifrik.shared.Actor;
import com.ifrik.shared.PageResponse;
import com.ifrik.shared.Pagination;
import com.ifrik.shared.web.DecisionRequest;
import com.ifrik.transfer.CreationResult;
import com.ifrik.transfer.DepositProofCommand;
import com.ifrik.transfer.DepositProofView;
import com.ifrik.transfer.NewTransfer;
import com.ifrik.transfer.ReceiptView;
import com.ifrik.transfer.TransferDepositInstructions;
import com.ifrik.transfer.TransferSearch;
import com.ifrik.transfer.TransferService;
import com.ifrik.transfer.TransferStatus;
import com.ifrik.transfer.TransferSummaryView;
import com.ifrik.transfer.TransferView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/** Transferts du client connecté (écrans C05 à C08). */
@RestController
@RequestMapping("/api/v1/transfers")
@Tag(name = "Transferts (client)")
class TransferController {

    static final String IDEMPOTENCY_HEADER = "Idempotency-Key";
    private static final Set<String> SORTABLE = Set.of("createdAt", "updatedAt", "amountXaf", "totalXaf", "reference");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Order.desc("createdAt"));

    private final TransferService transfers;

    TransferController(TransferService transfers) {
        this.transfers = transfers;
    }

    record QuoteRequest(String originCountry, String destinationCountry, Long amountXaf) {
    }

    @PostMapping("/quote")
    @Operation(summary = "Simuler frais et total sans rien créer (frais indicatifs)")
    Quote quote(Actor actor, @RequestBody QuoteRequest request) {
        return transfers.quote(actor, request.originCountry(), request.destinationCountry(), request.amountXaf());
    }

    @PostMapping
    @Operation(summary = "Créer le transfert (En attente de dépôt). Idempotency-Key conseillé ; 200 si la requête a déjà abouti")
    ResponseEntity<TransferView> create(Actor actor, @RequestBody NewTransfer request,
            @RequestHeader(name = IDEMPOTENCY_HEADER, required = false) String idempotencyKey) {
        CreationResult<TransferView> result = transfers.create(actor, request, idempotencyKey);
        return created(result, result.value().id());
    }

    @GetMapping
    @Operation(summary = "Mes transferts : filtres statut, sens, période, recherche sur la référence ou le bénéficiaire")
    PageResponse<TransferSummaryView> list(Actor actor, @RequestParam(required = false) List<TransferStatus> status,
            @RequestParam(required = false) String originCountry,
            @RequestParam(required = false) String destinationCountry,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, Pageable pageable) {
        return transfers.listMine(actor, new TransferSearch(status, originCountry, destinationCountry, from, to, q),
                Pagination.sanitize(pageable, SORTABLE, DEFAULT_SORT));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Détail : montants, bénéficiaire, justificatifs, chronologie, actions possibles")
    TransferView get(Actor actor, @PathVariable UUID id) {
        return transfers.getMine(actor, id);
    }

    @GetMapping("/{id}/deposit-instructions")
    @Operation(summary = "Instructions de dépôt : points et comptes fictifs du pays d'origine, mention de démonstration")
    TransferDepositInstructions depositInstructions(Actor actor, @PathVariable UUID id) {
        return transfers.depositInstructions(actor, id);
    }

    @GetMapping("/{id}/deposit-proofs")
    @Operation(summary = "Justificatifs successifs et leur décision")
    List<DepositProofView> depositProofs(Actor actor, @PathVariable UUID id) {
        return transfers.depositProofs(actor, id);
    }

    @PostMapping(path = "/{id}/deposit-proofs", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Déclarer le dépôt avec un justificatif (JPEG, PNG ou PDF). Idempotency-Key conseillé")
    ResponseEntity<TransferView> submitDepositProof(Actor actor, @PathVariable UUID id,
            @RequestPart(name = "file", required = false) MultipartFile file,
            @RequestParam(required = false) Long version,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate depositDate,
            @RequestParam(required = false) String declaredReference,
            @RequestParam(required = false) UUID collectionPointId,
            @RequestHeader(name = IDEMPOTENCY_HEADER, required = false) String idempotencyKey) throws IOException {
        DepositProofCommand command = new DepositProofCommand(version, depositDate, declaredReference,
                collectionPointId, file == null ? null : file.getOriginalFilename(),
                file == null ? null : file.getBytes());
        CreationResult<TransferView> result = transfers.submitDepositProof(actor, id, command, idempotencyKey);
        return result.created()
                ? ResponseEntity.status(201).body(result.value())
                : ResponseEntity.ok(result.value());
    }

    @GetMapping("/{id}/receipt")
    @Operation(summary = "Reçu simulé, seulement au statut PAID (sinon RECEIPT_NOT_AVAILABLE)")
    ReceiptView receipt(Actor actor, @PathVariable UUID id) {
        return transfers.receipt(actor, id);
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Annuler son transfert, seulement en attente de dépôt ; motif facultatif")
    TransferView cancel(Actor actor, @PathVariable UUID id, @Valid @RequestBody DecisionRequest request) {
        return transfers.cancelByClient(actor, id, request.version(), request.reason());
    }

    private static ResponseEntity<TransferView> created(CreationResult<TransferView> result, UUID id) {
        if (!result.created()) {
            return ResponseEntity.ok(result.value());
        }
        URI location = ServletUriComponentsBuilder.fromCurrentRequestUri().path("/{id}").buildAndExpand(id).toUri();
        return ResponseEntity.created(location).body(result.value());
    }
}
