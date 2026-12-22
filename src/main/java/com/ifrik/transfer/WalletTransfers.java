package com.ifrik.transfer;

import com.ifrik.shared.Actor;
import java.util.UUID;

/** Transfert réglé depuis le portefeuille du client. Appelé par le module wallet, dans la transaction du débit. */
public interface WalletTransfers {

    /** {@code totalXaf} : montant et frais à débiter. */
    record Paid(UUID id, String reference, String originCountry, long totalXaf) {
    }

    /** Confirme le dépôt sans justificatif. Transfert d'un autre client : 404. */
    Paid pay(Actor client, UUID transferId, Long version);
}
