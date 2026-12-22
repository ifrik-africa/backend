package com.ifrik.transfer;

import com.ifrik.shared.Actor;

/**
 * Dépôt et retrait d'espèces en agence. Le module agency appelle ces méthodes dans la transaction qui déplace les UV :
 * le statut et les UV changent ensemble, ou pas du tout. {@code Desk} désigne l'agence qui agit.
 */
public interface AgencyTransfers {

    record Desk(Actor actor, String country, String label) {
    }

    /** Seuls les transferts que cette agence peut encaisser ou payer sont visibles ; sinon 404. */
    AgencyTransferView find(Desk desk, String reference);

    /** Le client a versé le total en espèces : le dépôt est confirmé, sans justificatif. */
    AgencyTransferView cashIn(Desk desk, String reference, Long version);

    /**
     * Compte l'essai et vérifie le code secret. À appeler avant {@link #cashOut}, hors transaction, pour qu'un code
     * faux reste compté.
     */
    void checkPickupCode(Desk desk, String reference, String code);

    /** Les espèces ont été remises au bénéficiaire : le transfert est payé. */
    AgencyTransferView cashOut(Desk desk, String reference, Long version, String code);
}
