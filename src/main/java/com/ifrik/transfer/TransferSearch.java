package com.ifrik.transfer;

import java.time.LocalDate;
import java.util.List;

/** Filtres des listes : statuts, sens, période de création (dates de Douala), recherche libre (back-office). */
public record TransferSearch(List<TransferStatus> statuses, String originCountry, String destinationCountry,
        LocalDate createdFrom, LocalDate createdTo, String query) {

    public static TransferSearch none() {
        return new TransferSearch(null, null, null, null, null, null);
    }
}
