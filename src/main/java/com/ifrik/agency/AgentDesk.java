package com.ifrik.agency;

import com.ifrik.ledger.Ledger;
import com.ifrik.shared.Actor;
import java.util.List;
import java.util.UUID;

/** Guichet d'un agent, pour les opérations des clients : paie les commissions et surveille le solde. */
public interface AgentDesk {

    record Desk(UUID agencyId, UUID superPartnerId, UUID managerUserId, String code, String name, String country) {
    }

    /** Guichet de l'agent connecté. AGENCY_SUSPENDED si lui ou son super partenaire est suspendu. */
    Desk mine(Actor actor);

    /** Guichet d'un agent, avec le même contrôle. */
    Desk active(UUID agencyId);

    /** Même guichet sans contrôle, pour l'affichage. */
    Desk any(UUID agencyId);

    /**
     * Passe {@code entries} puis les commissions de la première écriture, dans la transaction en cours.
     * {@code key} et {@code hash} : voir {@link Ledger#once}, sinon null.
     */
    Ledger.Receipt post(Desk desk, UUID actorUserId, String key, String hash, List<Ledger.Entry> entries);
}
