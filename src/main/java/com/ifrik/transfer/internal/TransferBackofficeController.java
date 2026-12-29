package com.ifrik.transfer.internal;

import com.ifrik.shared.Actor;
import com.ifrik.shared.PageResponse;
import com.ifrik.shared.Pagination;
import com.ifrik.shared.web.DecisionRequest;
import com.ifrik.shared.web.VersionRequest;
import com.ifrik.transfer.CommentView;
import com.ifrik.transfer.DepositProofView;
import com.ifrik.transfer.ReceiptView;
import com.ifrik.transfer.TransferSearch;
import com.ifrik.transfer.TransferService;
import com.ifrik.transfer.TransferStatus;
import com.ifrik.transfer.TransferSummaryView;
import com.ifrik.transfer.TransferView;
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
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Traitement des transferts par l'opérateur (écrans B02 et B04). */
@RestController
@RequestMapping("/api/v1/backoffice/transfers")
@Tag(name = "Back-office : transferts")
class TransferBackofficeController {

    private static final Set<String> SORTABLE = Set.of("createdAt", "updatedAt", "amountXaf", "totalXaf", "reference",
            "status");
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"));
    /** Au statut PROOF_SUBMITTED, la dernière modification est l'envoi du justificatif : plus ancien d'abord. */
    private static final Sort DEPOSIT_QUEUE = Sort.by(Sort.Order.asc("updatedAt"));

    private final TransferService transfers;

    TransferBackofficeController(TransferService transfers) {
        this.transfers = transfers;
    }

    record CommentRequest(String text) {
    }

    @GetMapping
    @Operation(summary = "Liste des transferts ; status=PROOF_SUBMITTED donne la file « Dépôts à vérifier »")
    PageResponse<TransferSummaryView> list(@RequestParam(required = false) List<TransferStatus> status,
            @RequestParam(required = false) String originCountry,
            @RequestParam(required = false) String destinationCountry,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, Pageable pageable) {
        Sort defaultSort = status != null && status.size() == 1 && status.getFirst() == TransferStatus.PROOF_SUBMITTED
                ? DEPOSIT_QUEUE
                : NEWEST_FIRST;
        return transfers.search(new TransferSearch(status, originCountry, destinationCountry, from, to, q),
                Pagination.sanitize(pageable, SORTABLE, defaultSort));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Détail complet : client, justificatifs, journal avec notes internes, actions possibles")
    TransferView get(@PathVariable UUID id) {
        return transfers.getForStaff(id);
    }

    @GetMapping("/{id}/deposit-proofs")
    @Operation(summary = "Justificatifs successifs et leur décision")
    List<DepositProofView> depositProofs(Actor actor, @PathVariable UUID id) {
        return transfers.depositProofs(actor, id);
    }

    @GetMapping("/{id}/receipt")
    @Operation(summary = "Reçu simulé d'un transfert payé")
    ReceiptView receipt(Actor actor, @PathVariable UUID id) {
        return transfers.receipt(actor, id);
    }

    @PostMapping("/{id}/confirm-deposit")
    @Operation(summary = "Confirmer les fonds : PROOF_SUBMITTED vers DEPOSIT_CONFIRMED, justificatif accepté")
    TransferView confirmDeposit(Actor actor, @PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
        return transfers.confirmDeposit(actor, id, request.version());
    }

    @PostMapping("/{id}/reject-deposit")
    @Operation(summary = "Refuser le justificatif : DEPOSIT_TO_COMPLETE, motif obligatoire et visible du client")
    TransferView rejectDeposit(Actor actor, @PathVariable UUID id, @Valid @RequestBody DecisionRequest request) {
        return transfers.rejectDeposit(actor, id, request.version(), request.reason());
    }

    @PostMapping("/{id}/start-processing")
    @Operation(summary = "Autoriser le décaissement : DEPOSIT_CONFIRMED vers PROCESSING ; avant cela, aucune agence ne peut payer")
    TransferView startProcessing(Actor actor, @PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
        return transfers.startProcessing(actor, id, request.version());
    }

    @PostMapping("/{id}/mark-paid")
    @Operation(summary = "Marquer payé (simulé, aucun paiement réel) : PROCESSING vers PAID")
    TransferView markPaid(Actor actor, @PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
        return transfers.markPaid(actor, id, request.version());
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Annuler avant PROCESSING, motif obligatoire ; remboursement à prévoir depuis DEPOSIT_CONFIRMED")
    TransferView cancel(Actor actor, @PathVariable UUID id, @Valid @RequestBody DecisionRequest request) {
        return transfers.cancelByOperator(actor, id, request.version(), request.reason());
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Rejeter avant PAID, motif obligatoire ; remboursement à prévoir après confirmation des fonds")
    TransferView reject(Actor actor, @PathVariable UUID id, @Valid @RequestBody DecisionRequest request) {
        return transfers.reject(actor, id, request.version(), request.reason());
    }

    @GetMapping("/{id}/comments")
    @Operation(summary = "Notes internes (jamais visibles du client)")
    List<CommentView> comments(@PathVariable UUID id) {
        return transfers.comments(id);
    }

    @PostMapping("/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Ajouter une note interne")
    CommentView addComment(Actor actor, @PathVariable UUID id, @RequestBody CommentRequest request) {
        return transfers.addComment(actor, id, request.text());
    }
}
