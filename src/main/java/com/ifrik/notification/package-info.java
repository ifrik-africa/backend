/**
 * Module notification : notifications in-app créées à partir des événements des modules kyc, transfer, agency et wallet, sans
 * doublon (contrainte unique sur l'identifiant de l'événement et le destinataire). Le texte est construit par le
 * front à partir du type et des paramètres.
 */
package com.ifrik.notification;
