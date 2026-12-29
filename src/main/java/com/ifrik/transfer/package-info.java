/**
 * Module transfer : devis, création du transfert (référence, frais et bénéficiaire figés, idempotence), justificatifs
 * de dépôt, décisions de l'opérateur, journal unique (chronologie client et notes internes) et reçu simulé.
 * API publique : {@link com.ifrik.transfer.TransferService}, {@link com.ifrik.transfer.TransferQueries},
 * {@link com.ifrik.transfer.AgencyTransfers} (espèces en agence), {@link com.ifrik.transfer.CounterTransfers} (demandes
 * saisies au guichet) et les
 * événements de {@link com.ifrik.transfer.TransferEvents}.
 */
package com.ifrik.transfer;
