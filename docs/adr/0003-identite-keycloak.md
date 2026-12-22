# 0003. Identité confiée à Keycloak

**Status**: Proposed (à confirmer par l'équipe)
**Date**: 2026-12-22
**Remplace**: la partie « Authentification » de l'[ADR 0001](0001-stack-architecture-backend.md) (jetons émis par l'API) et la table `refresh_token` de l'[ADR 0002](0002-modele-donnees-statuts.md) (AC-19).
**Numérotation**: les ADR 0001 et 0002 réservaient le numéro 0003 à la surface de l'API. Ce sujet prendra le numéro 0005.

## Contexte

Le plan prévoyait de coder notre propre gestion de l'identité (`TokenService`, rafraîchissement, limitation des tentatives), puis de la remplacer par Keycloak avant la production (PRD-07). C'était faire deux fois le même travail. La revue du plan demande de partir directement sur une solution existante.

## Décision

**Keycloak** gère les mots de passe, la connexion, les jetons, leur rotation et la limitation des tentatives. Le code maison équivalent est supprimé.

| Option | Pour | Contre |
|---|---|---|
| **Keycloak (retenu)** | Libre, OpenID Connect standard, s'héberge avec le reste dans Docker Compose, déjà envisagé dans l'ADR 0001 | Un service de plus à exploiter (mémoire, mises à jour, sauvegarde de sa base) |
| Supabase Auth | Très rapide à démarrer, offre hébergée | Apporte une plateforme complète (base, API, stockage) qui double la nôtre ; hébergement hors CEMAC dans l'offre gérée |
| Code maison | Rien à installer | Sécurité à maintenir nous-mêmes, travail jeté avant la production |

L'API ne dépend que d'OpenID Connect et de l'interface `IdentityProvider` : changer de fournisseur touche une classe.

## Fonctionnement

* **Inscription** : `POST /api/v1/auth/register` reste dans l'API, qui valide les données, crée le compte dans Keycloak puis dans `app_user`. Si l'enregistrement local échoue, le compte Keycloak est supprimé. La réponse ne contient plus de jetons.
* **Connexion, rafraîchissement, déconnexion** : entre le front et Keycloak (Authorization Code + PKCE, client `ifrik-web`), par e-mail ou par téléphone. `/auth/login`, `/auth/refresh` et `/auth/logout` n'existent plus.
* **Vérification** : l'API contrôle la signature, l'expiration, l'émetteur et l'audience `ifrik-api`.
* **Droits** : le rôle et l'activation restent dans `app_user`, relus à chaque requête et jamais tirés du jeton. Désactiver un compte coupe donc son accès aussitôt. `app_user.id` est le `sub` de Keycloak.
* **Réglages** : `keycloak/ifrik-realm.json`. Jeton d'accès de 15 minutes, session de 7 jours, rotation des jetons de rafraîchissement, ralentissement après 5 échecs sans blocage définitif.

## Conséquences

* Travail évité : IDN-02, 03, 04, 06, 07, 11, 12, et PRD-01, 04, 05, 07. Travail ajouté : PRD-13 (Keycloak en production).
* Le front doit utiliser une bibliothèque OpenID Connect au lieu du formulaire de connexion de l'API. La page de connexion est celle de Keycloak, à mettre aux couleurs d'IFRIK.
* Les comptes créés avant cette version n'existent pas dans Keycloak : en local, recréer le volume de base de données.
* Après une déconnexion, un jeton d'accès déjà émis reste valable 15 minutes au plus (PRD-06).
* Le fichier de realm n'est lu qu'à la création du realm. Ensuite, les réglages se changent dans la console.

## Avant la production

Mode `start` en HTTPS derrière Caddy, console d'administration non exposée, adresses de redirection réelles, serveur SMTP pour « mot de passe oublié », second facteur pour les opérateurs et les agents, sauvegarde de la base `keycloak`.
