/**
 * Module identity : comptes, rôles, inscription et contrôle des jetons. Keycloak connecte les utilisateurs (ADR 0003).
 * API publique : {@link com.ifrik.identity.UserDirectory} et l'interface {@link com.ifrik.identity.KycStatusProvider}
 * qu'un autre module implémente pour fournir le statut KYC résumé.
 */
package com.ifrik.identity;
