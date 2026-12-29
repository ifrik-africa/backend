package com.ifrik.agency;

import com.ifrik.shared.Actor;
import java.util.Set;
import java.util.UUID;

/** Habilitations d'une agence, vues par les autres modules. */
public interface AgencyAccess {

    /**
     * Agences dont l'utilisateur, un super partenaire, peut décider les dossiers KYC : la sienne et celles de ses
     * agents. Vide sans l'habilitation KYC_APPROVAL, donc toujours pour un agent. AGENCY_SUSPENDED si l'agence est suspendue.
     */
    Set<UUID> kycApprovalScope(Actor actor);
}
