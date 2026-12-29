package com.ifrik.transfer;

import com.ifrik.collection.Quote;
import com.ifrik.shared.PageResponse;
import com.ifrik.transfer.AgencyTransfers.Desk;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;

/**
 * Demande de transfert saisie au guichet pour un client présent (ADR 0006). Une agence ne voit que les demandes qu'elle
 * a saisies ou encaissées ; les autres répondent 404.
 */
public interface CounterTransfers {

    /** Impression d'une demande : {@code number} vaut 1 pour l'original, plus pour un duplicata. */
    record FormPrint(CounterRequestView request, int number) {

        public boolean duplicate() {
            return number > 1;
        }
    }

    /** Frais et total, à montrer au client avant l'enregistrement. Le départ est le pays de l'agence. */
    Quote quote(Desk desk, UUID clientUserId, String originCountry, String destinationCountry, Long amountXaf);

    /** Mêmes règles que la création par le client, avec en plus un motif obligatoire. */
    CreationResult<CounterRequestView> create(Desk desk, UUID clientUserId, NewTransfer request,
            String idempotencyKey);

    /** {@code query} : référence, ou nom ou téléphone du client. */
    PageResponse<CounterRequestView> search(Desk desk, UUID clientUserId, List<TransferStatus> statuses, String query,
            Pageable pageable);

    CounterRequestView get(Desk desk, String reference);

    /** Trace l'impression. À appeler dans la transaction qui produit le document. */
    FormPrint print(Desk desk, String reference);
}
