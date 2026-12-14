package com.ifrik.collection;

/** Devis : rien n'est enregistré. Les frais sont toujours indicatifs (à confirmer). */
public record Quote(String originCountry, String destinationCountry, long amountXaf, int feeRateBp, long feeXaf,
        long totalXaf, boolean indicative) {
}
