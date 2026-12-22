package com.ifrik.transfer;

import java.util.UUID;

/**
 * Ce qu'une agence voit d'un transfert. {@code operation} vaut CASH_IN (encaisser {@code cashXaf}, frais compris) ou
 * CASH_OUT (remettre {@code cashXaf} au bénéficiaire), et est vide si l'agence n'a rien à faire. Le nom du bénéficiaire
 * n'est donné que pour un retrait, pour contrôler sa pièce d'identité.
 */
public record AgencyTransferView(UUID id, String reference, TransferStatus status, Operation operation, long cashXaf,
        String beneficiaryFullName, Long version) {

    public enum Operation {
        CASH_IN,
        CASH_OUT
    }
}
