/**
 * Module counter : le guichet de l'agent (ADR 0006). Fiche client et KYC manuel, demande de transfert, PDF à signer,
 * recherche et suivi, et décision KYC par une agence habilitée. Il assemble les modules kyc, transfer et agency, qui
 * gardent leurs règles ; aucun autre module ne dépend de lui.
 */
package com.ifrik.counter;
