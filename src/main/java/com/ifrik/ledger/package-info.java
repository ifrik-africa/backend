/**
 * Module ledger : grand livre des UV (unités de valeur, 1 UV = 1 XAF) et barème des frais, taxes et commissions.
 * Il ne connaît que des comptes ; les règles métier sont dans agency et wallet (ADR 0004).
 * API publique : {@link com.ifrik.ledger.Ledger} et {@link com.ifrik.ledger.Tariffs}.
 */
package com.ifrik.ledger;
