package com.ifrik.transfer;

import java.time.Instant;
import java.util.UUID;

/**
 * Demande de transfert vue du guichet. {@code receivedXaf} est vide tant qu'une agence habilitée n'a pas confirmé
 * l'encaissement. {@code pickupCode} n'est donné qu'à l'agence qui a encaissé, pour un client sans compte en ligne :
 * c'est elle qui le lui remet. {@code printCount} : nombre d'impressions déjà faites.
 */
public record CounterRequestView(UUID id, String reference, UUID clientId, String clientName, String clientPhone,
        String originCountry, String destinationCountry, long amountXaf, long feeXaf, long totalXaf,
        boolean feesIndicative, String purpose, TransferView.Beneficiary beneficiary, TransferStatus status,
        String statusLabel, String statusReason, Long receivedXaf, String pickupCode, int printCount,
        Instant createdAt, Instant paidAt, Long version) {
}
