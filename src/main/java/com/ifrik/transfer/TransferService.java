package com.ifrik.transfer;

import com.ifrik.collection.Quote;
import com.ifrik.shared.Actor;
import com.ifrik.shared.PageResponse;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;

/**
 * Actions sur les transferts. Un client n'accède qu'à ses propres transferts (sinon 404). Les actions de l'opérateur
 * sont aussi ouvertes à l'admin. Toute action qui change un statut exige la version lue par l'appelant.
 */
public interface TransferService {

    // Client

    Quote quote(Actor actor, String originCountry, String destinationCountry, Long amountXaf);

    CreationResult<TransferView> create(Actor actor, NewTransfer request, String idempotencyKey);

    PageResponse<TransferSummaryView> listMine(Actor actor, TransferSearch search, Pageable pageable);

    TransferView getMine(Actor actor, UUID transferId);

    TransferDepositInstructions depositInstructions(Actor actor, UUID transferId);

    CreationResult<TransferView> submitDepositProof(Actor actor, UUID transferId, DepositProofCommand command,
            String idempotencyKey);

    /** Client : son transfert seulement ; opérateur ou admin : tout transfert. */
    List<DepositProofView> depositProofs(Actor actor, UUID transferId);

    /** Client : son transfert seulement ; opérateur ou admin : tout transfert. */
    ReceiptView receipt(Actor actor, UUID transferId);

    TransferView cancelByClient(Actor actor, UUID transferId, Long version, String reason);

    // Opérateur ou admin

    PageResponse<TransferSummaryView> search(TransferSearch search, Pageable pageable);

    TransferView getForStaff(UUID transferId);

    TransferView confirmDeposit(Actor actor, UUID transferId, Long version);

    TransferView rejectDeposit(Actor actor, UUID transferId, Long version, String reason);

    TransferView startProcessing(Actor actor, UUID transferId, Long version);

    TransferView markPaid(Actor actor, UUID transferId, Long version);

    TransferView cancelByOperator(Actor actor, UUID transferId, Long version, String reason);

    TransferView reject(Actor actor, UUID transferId, Long version, String reason);

    List<CommentView> comments(UUID transferId);

    CommentView addComment(Actor actor, UUID transferId, String text);
}
