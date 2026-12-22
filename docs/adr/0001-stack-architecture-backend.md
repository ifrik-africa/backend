# 0001. Stack et architecture du backend IFRIK

**Status**: Accepted
**Date**: 2026-12-09
**Mode**: ARCHITECTURE
**Remplacé en partie par**: [0003. Identité confiée à Keycloak](0003-identite-keycloak.md) (tout ce qui concerne la connexion et l'émission des jetons). Réseau d'agences : [0004](0004-agences-uv.md).
**Périmètre**: backend uniquement (API REST). Le front web est un projet séparé.
**Source**: Cahier des charges fonctionnel IFRIK v1.0 du 11 novembre 2026 (maquette interactive, transferts intra CEMAC).

## Summary

Le backend IFRIK est une seule application écrite en **Java 25** avec **Spring Boot 4**, découpée en modules métier contrôlés par **Spring Modulith**. Elle expose une **API REST JSON** décrite automatiquement en **OpenAPI** (le contrat que le front utilise pour générer son code d'appel). Les données vont dans **PostgreSQL** (accès par Spring Data JPA, schéma versionné avec Flyway). Les fichiers fictifs (pièces KYC, justificatifs) sont rangés **sur disque derrière une interface remplaçable**. Les utilisateurs se connectent par un login qui renvoie des **jetons JWT** (des jetons signés que l'API vérifie à chaque appel). Les notifications restent **internes, stockées en base**. Le front **relit l'API** pour voir les changements. Un **profil « demo »** charge les données fictives du cahier des charges et sait tout remettre à zéro. L'ensemble tourne dans **Docker Compose**, en local comme sur un petit VPS pour la démo.

C'est une base de démo, construite proprement pour pouvoir devenir le vrai produit après validation des associés.

## Context

* IFRIK n'a ni application ni back-office. Le cahier des charges (CDC) décrit une maquette de démonstration pour les associés : transferts Tchad ↔ Cameroun dans les deux sens, KYC (vérification d'identité) simulé, dépôt déclaré avec justificatif, contrôle par un opérateur, puis statuts jusqu'à « Payé ». Toutes les données sont fictives et aucun vrai paiement n'a lieu.
* Décision de l'équipe : on code **uniquement le backend**. Le front web est réalisé dans un autre projet ; une application mobile native est l'évolution probable.
* Ambition retenue : **démo, base évolutive**. Le backend doit faire tourner les scénarios S1 à S5 du CDC, avec une structure qui tiendra le passage en production une fois les points de la section 14 du CDC arbitrés.
* Projet vierge : pas de code, pas d'`AGENTS.md`, pas de roadmap. Cet ADR est une **décision autonome** : aucune ligne de roadmap ne le relie pour l'instant.
* Contraintes du CDC qui pèsent sur la stack :
  * trois rôles (client, opérateur, admin optionnel) avec des droits différents ;
  * deux cycles de statuts avec transitions contrôlées (dossier KYC, transfert) et un journal d'actions consultable ;
  * envoi de fichiers (pièces KYC recto et verso, justificatifs de dépôt) ;
  * vues client et opérateur cohérentes entre elles (scénario S5) ;
  * libellés en français, mais architecture prête pour d'autres langues et d'autres corridors ;
  * coordonnées de dépôt toujours signalées comme fictives.

## Requirements

Exigences tirées du CDC que cette stack doit permettre de tenir. Le détail fonctionnel (endpoints, champs, transitions exactes) sera fixé dans les ADR suivants (voir Follow-up).

| ID | Exigence | Source CDC |
|---|---|---|
| AC-1 | L'API sert trois rôles (`CLIENT`, `OPERATOR`, `ADMIN`) et refuse toute action hors du rôle, ou sur une donnée qui n'appartient pas au client. | §3 |
| AC-2 | Les changements de statut KYC et transfert passent par des règles de transition côté serveur. Une transition interdite est refusée avec un code d'erreur clair. | §7 |
| AC-3 | Chaque changement de statut est historisé (qui, quand, ancien statut, nouveau statut, motif) et lisible dans le détail. | §7, C08, B04 |
| AC-4 | Un client dont le KYC n'est pas validé ne peut pas créer de transfert. L'API renvoie un code d'erreur dédié, que le front transforme en écran de blocage. | §7, R03 |
| AC-5 | Les deux sens TD → CM et CM → TD sont supportés, et les instructions de dépôt dépendent du pays d'origine. | §6.2, R02 |
| AC-6 | L'API accepte l'envoi de fichiers (pièces KYC, justificatifs) et ne les sert qu'aux personnes autorisées. | §6.1, §6.3 |
| AC-7 | Toute coordonnée de dépôt renvoyée porte un indicateur de démo et la mention de démonstration exigée par le CDC (« DÉMONSTRATION : NE PAS EFFECTUER DE VERSEMENT »). | §6.3, R07 |
| AC-8 | Une décision de l'opérateur est visible côté client dès la lecture suivante de l'API (aucun cache ne masque le changement). | S5, R05 |
| AC-9 | En profil démo, le jeu de données fictives du CDC (§11) et les comptes démo client, opérateur et admin existent au démarrage, et peuvent être remis à zéro. | §11, §12 |
| AC-10 | Le contrat d'API est publié en OpenAPI pour que le front génère son client. | décision équipe |

## Options considered

Chaque couche a été choisie une par une avec l'équipe.

| Couche | Retenu | Écartés, et pourquoi |
|---|---|---|
| Forme générale | Monolithe modulaire (un seul déployable) | API et SPA séparées : la SPA sort du périmètre de toute façon. Monorepo à plusieurs applications : trop de cérémonie pour une démo. |
| Périmètre | Backend seul (API REST) | Interface embarquée (React servi par Spring, Thymeleaf + htmx, Vaadin) : l'interface est faite par un autre projet. |
| Langage | Java 25 (LTS) | TypeScript, Python, PHP : l'équipe choisit Java et Spring Boot. |
| Framework | Spring Boot 4.x + Spring Modulith | Découle du choix Java. Spring Boot 3.5 n'a plus de support open source depuis juin 2026. |
| Base de données | PostgreSQL | MySQL ou MariaDB : un peu moins riche (jsonb, contraintes). H2 en mémoire : données perdues au redémarrage, contraire à une base évolutive. |
| Accès aux données | Spring Data JPA + Flyway | Spring Data JDBC : moins d'automatismes. jOOQ : plus d'outillage à monter. |
| Build | Maven | Gradle Kotlin DSL : plus souple, mais scripts plus lourds à maintenir. |
| Authentification | Spring Security, JWT émis par l'API et vérifiés en mode « resource server » | Keycloak : un service de plus à opérer dès la démo. Session et cookie : mal adapté au mobile et à un front sur un autre domaine. |
| Contrat d'API | Code d'abord, OpenAPI généré par springdoc | Contrat d'abord (openapi.yaml écrit à la main) : plus lent à démarrer. |
| Fichiers | Interface `FileStorage`, disque local (volume Docker) | S3 compatible dès maintenant (MinIO) : un conteneur de plus. Fichiers en base : la base grossit vite, mauvaise habitude pour la prod. |
| Hébergement | Docker Compose en local et sur un petit VPS | PaaS (Render, Railway, Fly.io) : volume persistant à gérer, coût qui monte plus vite. Local seul : pas d'API accessible pour le front et la démo. |
| Notifications | In-app, stockées en base | En plus, e-mails capturés par Mailpit : un conteneur de plus. Aucune : le CDC demande des notifications simulées. |
| Synchronisation | Le front relit l'API (polling) | Server-Sent Events : plus de code et de connexions ouvertes à gérer. WebSocket : surdimensionné. |
| Données démo | Profil « demo » + endpoint de remise à zéro | Chargement seul : remise à zéro à la main. Migrations Flyway de données : mélange schéma et données de démo. |

## Decision

On construit le backend IFRIK comme un **monolithe modulaire Spring Boot 4 en Java 25**, compilé avec **Maven**, qui expose une **API REST JSON** sous `/api/v1` documentée en **OpenAPI** (springdoc). Les données sont dans **PostgreSQL** (Spring Data JPA + Flyway). L'**authentification se fait par JWT** émis et vérifié par l'API (Spring Security). Les **fichiers sont stockés sur disque derrière une interface `FileStorage`**. Les **notifications sont in-app**. Un **profil Spring « demo »** gère les données fictives et leur remise à zéro. Le tout est livré en **image Docker** et lancé par **Docker Compose**, en local et sur un VPS.

## Rationale

* **Un seul déployable, des frontières nettes.** Un monolithe est le plus simple à coder, tester et déployer pour une petite équipe. Spring Modulith vérifie en test que les modules ne passent que par leurs API publiques, et il transporte les événements métier entre modules (par exemple « dépôt confirmé » vers les notifications) de façon fiable, grâce à un registre d'événements en base. On garde la simplicité du monolithe sans qu'il devienne un plat de spaghettis, et un module pourra être extrait plus tard si un jour c'est utile.
* **Java 25 + Spring Boot 4.** Java 25 est la version LTS actuelle (support long au moins jusqu'en 2030). Spring Boot 4 est la génération en cours ; démarrer sur la 3.5, sans support open source depuis juin 2026, serait une dette immédiate.
* **PostgreSQL + JPA + Flyway.** Des transactions et des contraintes solides protègent les changements de statut. Le type jsonb accueille les coordonnées du bénéficiaire, qui varient selon le mode de réception. Flyway donne un schéma versionné et rejouable, indispensable pour passer de la démo au réel sans tout refaire.
* **JWT émis par l'API, vérifié en mode resource server.** Aucune infrastructure en plus pour la démo. Ça marche pour un front web sur un autre domaine comme pour une future appli mobile : le jeton voyage dans l'en-tête `Authorization`, sans cookie, donc sans risque CSRF (une attaque qui abuse des cookies du navigateur). Spring Security vérifie les jetons mais ne les émet pas : on écrit un petit service d'émission (une centaine de lignes, voir « Authentification et autorisations »). Comme la vérification utilise le mode standard « resource server », passer plus tard à un fournisseur d'identité externe (Keycloak ou autre) revient à supprimer ce service et à pointer la vérification vers l'émetteur externe.
* **Code d'abord + OpenAPI généré.** C'est le plus rapide pour une petite équipe. La spec générée est publiée et le front en tire son client d'API : le contrat reste la référence commune.
* **`FileStorage` + disque local.** Le minimum pour la démo, sans enfermer le métier : passer à un stockage S3 demande une nouvelle implémentation de l'interface, sans toucher au reste.
* **Docker Compose partout.** La même recette en local et sur le VPS évite les surprises le jour de la démo. Le coût est très bas, et la solution reste portable vers un hébergeur en zone CEMAC si la réglementation l'exige plus tard.
* **Notifications in-app + polling.** On respecte le « simulé » du CDC (rien ne part vers l'extérieur) et on obtient la synchronisation du scénario S5 sans infrastructure temps réel. Au volume d'une démo, le polling ne coûte rien.
* **Profil démo + remise à zéro.** Les associés verront S1 à S5 plusieurs fois : revenir à l'état initial en un seul appel évite les démos ratées. Ce code n'existe pas hors du profil démo, il ne peut donc pas fuiter en production.

## Proposed stack

### Socle

| Couche | Choix | Précisions |
|---|---|---|
| Langage | Java 25 (LTS) | image Docker Eclipse Temurin 25 JRE |
| Framework | Spring Boot 4.x, dernière version stable au démarrage du projet | 4.2.x si sa sortie stable est confirmée sur spring.io, sinon 4.1.x |
| Modularité | Spring Modulith (BOM `spring-modulith-bom` aligné sur la version de Spring Boot) | vérification des modules en test, registre d'événements JDBC |
| Build | Maven, avec le wrapper `mvnw` versionné | `spring-boot-maven-plugin` |
| Web | Spring Web MVC, Jackson (JSON), Bean Validation | |
| Documentation API | springdoc-openapi v3 (la ligne compatible Spring Boot 4) | spec sur `/v3/api-docs`, Swagger UI sur `/swagger-ui.html` |
| Base de données | PostgreSQL, dernière version majeure stable (image Docker officielle) | |
| Accès aux données | Spring Data JPA (Hibernate) | |
| Migrations | Flyway, scripts SQL dans `src/main/resources/db/migration` | aucune donnée de démo dans les migrations |
| Sécurité | Spring Security + OAuth2 Resource Server (JWT) | |
| Tests | JUnit 5, Spring Boot Test, Testcontainers PostgreSQL | |
| Conteneurs | Docker, Docker Compose, reverse proxy Caddy sur le VPS | HTTPS automatique |

### Organisation en modules (Spring Modulith)

Package racine proposé : `com.ifrik` (à ajuster si l'équipe possède un nom de domaine). Un sous package par module :

| Module | Rôle | Écrans du CDC servis |
|---|---|---|
| `identity` | comptes, rôles, inscription, login, jetons | C02, B01 |
| `kyc` | dossier KYC du client, pièces, statuts, revue opérateur | C03, C04, B03 |
| `transfer` | demande de transfert, bénéficiaire, référence, frais indicatifs, justificatifs de dépôt, statuts, historique | C03, C05, C06, C07, C08, B04 |
| `collection` | pays, corridors, canaux et points ou comptes de collecte fictifs, instructions de dépôt | C06, B05 |
| `document` | stockage des fichiers (interface `FileStorage`, métadonnées, contrôle d'accès au téléchargement) | C04, C07, B03, B04 |
| `notification` | notifications in-app créées à partir des événements métier | C03 |
| `backoffice` | lectures agrégées pour le tableau de bord opérateur (compteurs par statut, files « KYC à traiter » et « Dépôts à vérifier ») | B02 |
| `demo` | jeu de données fictives et remise à zéro, actif seulement avec le profil `demo` | tous |
| `shared` | types communs : montant XAF, pays, codes d'erreur | |

Règles :
* Chaque module expose une petite API publique (services et événements). Les autres modules n'accèdent jamais à ses entités ni à ses dépôts (repositories). Un test Spring Modulith le vérifie à chaque build.
* Les règles de transition de statut vivent dans l'entité principale du module, en Java simple : une enum de statuts et une table des transitions autorisées par rôle. Pas de moteur de workflow.
* Le module `backoffice` ne lit jamais les tables des autres modules. Il appelle leurs services de lecture publics (par exemple compter les dossiers KYC par statut, lister les dépôts à vérifier).

### API REST

* Préfixe `/api/v1`, JSON, noms de ressources au pluriel.
* Erreurs au format Problem Details (RFC 9457, type `application/problem+json`), avec une propriété `code` stable (par exemple `KYC_NOT_VALIDATED`, `INVALID_STATUS_TRANSITION`, `SAME_COUNTRY`) que le front traduit. Le texte `detail` est en français.
* Listes paginées (`page`, `size`, `sort`) avec filtres (statut, période, sens) pour C08 et B04.
* Statuts, pays et canaux sont renvoyés sous forme de codes (`PENDING_DEPOSIT`, `TD`, `CM`, `BANK`). Le front gère les libellés, ce qui prépare l'arrivée d'autres langues.
* Contrôle de concurrence : chaque ressource modifiable porte une `version` (verrou optimiste JPA), renvoyée dans les lectures. Les endpoints qui changent un statut **exigent** cette `version` dans le corps de la requête. Si elle ne correspond plus (par exemple deux opérateurs sur le même dossier), l'API répond 409 et rien n'est modifié.
* Idempotence : `POST /api/v1/transfers` et l'envoi d'un justificatif acceptent un en-tête `Idempotency-Key`. La même clé, pour le même utilisateur, dans les 24 heures, renvoie le résultat déjà créé au lieu d'en créer un second (un double clic ne crée pas deux transferts).
* Pas d'en-tête de cache sur les ressources métier (AC-8).

### Authentification et autorisations

> Remplacé par l'[ADR 0003](0003-identite-keycloak.md), sauf les règles d'accès par rôle, le contrôle de propriété et l'API sans état.

* Endpoints : `POST /api/v1/auth/register`, `/login`, `/refresh`, `/logout`.
* Jeton d'accès : JWT signé en RSA (RS256), valable 15 minutes.
  * Émission : un service `TokenService` du module `identity` signe les jetons avec le `NimbusJwtEncoder` de Spring Security (module `spring-security-oauth2-jose`). La paire de clés RSA arrive par variables d'environnement (`IFRIK_JWT_PRIVATE_KEY`, `IFRIK_JWT_PUBLIC_KEY`), jamais dans le dépôt, et porte un identifiant `kid`.
  * Contenu : `sub` (identifiant utilisateur), `roles` (converti en autorités `ROLE_CLIENT`, `ROLE_OPERATOR`, `ROLE_ADMIN`), `iss` et `aud` propres à IFRIK.
  * Vérification : le resource server utilise directement la clé publique locale (`NimbusJwtDecoder` avec la clé publique) et contrôle la signature, l'expiration, `iss` et `aud`.
  * Pas d'endpoint JWKS pour l'instant : il ne sert à rien tant que l'API est son propre émetteur. Il deviendra inutile aussi avec un fournisseur externe, qui publie le sien.
  * Changer de clé (rotation) se fait par redéploiement et invalide tous les jetons en cours, ce qui est acceptable en démo.
* Jeton de rafraîchissement : valeur aléatoire opaque, stockée hachée en base, valable 7 jours, révoquée au logout.
  * Rotation à chaque usage, avec une « famille » de jetons : chaque nouveau jeton garde l'identifiant de famille du précédent.
  * Réutilisation d'un jeton déjà consommé : dans une courte fenêtre de grâce (30 secondes), l'API renvoie la même nouvelle paire, ce qui couvre deux appels de rafraîchissement simultanés du front. Au delà, c'est le signe d'un vol : toute la famille est révoquée et l'utilisateur doit se reconnecter.
* Mots de passe hachés avec l'encodeur délégué de Spring Security (BCrypt par défaut).
* Rôles `CLIENT`, `OPERATOR`, `ADMIN`. Règles d'accès par rôle sur les URL, plus un contrôle de propriété dans les services : un client ne lit que ses propres dossiers, transferts, fichiers et notifications.
* API sans état : pas de session, pas de cookie, protection CSRF désactivée. CORS limité aux origines du front listées en configuration.
* Limitation des tentatives de login par adresse IP et par compte, avec un délai qui grandit à chaque échec (backoff), **sans verrouillage de compte** : un verrouillage permettrait à n'importe qui de bloquer un client en tapant de faux mots de passe. Les compteurs sont en mémoire, ce qui suffit puisque l'API tourne en une seule instance.

### Fichiers

* Envoi en multipart vers l'API. Types acceptés : JPEG, PNG, PDF, vérifiés sur le contenu réel du fichier (sa signature binaire) et pas seulement sur l'extension. Taille maximale de 5 Mo par fichier, réglable.
* Stockage via l'interface `FileStorage` (implémentation `LocalDiskFileStorage`) dans un répertoire monté en volume Docker. Sur disque, le fichier porte un identifiant aléatoire ; le nom d'origine, le type, la taille et l'empreinte SHA 256 sont gardés en métadonnées.
* Limites aussi au niveau de Spring (`spring.servlet.multipart.max-file-size` et `max-request-size`), pour qu'un envoi géant soit coupé avant d'arriver dans le code.
* Téléchargement uniquement par un endpoint authentifié qui vérifie le droit d'accès, avec les en-têtes `Content-Disposition: attachment` et `X-Content-Type-Options: nosniff`. Aucun dossier n'est servi en statique. Le front récupère le fichier par un appel authentifié et l'affiche lui même en aperçu.
* Cohérence disque et base : le fichier est écrit sur disque, puis ses métadonnées en base dans la transaction. Si la transaction échoue, le fichier est supprimé juste après. Une tâche planifiée quotidienne supprime les fichiers sans ligne en base depuis plus d'une heure (fichiers orphelins).

### Événements, historique et notifications

* Chaque changement de statut écrit une ligne d'historique dans la même transaction (AC-3).
* Il publie aussi un événement métier (par exemple `KycValidated`, `DepositConfirmed`, `TransferPaid`). Le module `notification` l'écoute une fois la transaction validée et crée la notification.
* Le registre d'événements de Spring Modulith garde en base tout événement pas encore traité. La livraison est « au moins une fois » : on active `spring.modulith.events.republish-outstanding-events-on-restart=true` pour relancer au redémarrage les événements en attente, et l'écouteur de notifications est idempotent (une contrainte d'unicité sur l'identifiant de l'événement empêche les doublons).
* Endpoints côté client : liste de ses notifications, marquer une notification comme lue.

### Données métier et argent

* Montants en francs CFA (XAF) stockés en entiers (`BIGINT`), jamais en nombres à virgule : le XAF n'a pas de sous unité en pratique. Contrainte en base : montant strictement positif. Un plafond technique réglable (`IFRIK_TRANSFER_MAX_AMOUNT`) évite les saisies absurdes ; les vrais plafonds métier ne sont pas fixés par le CDC.
* Frais « indicatifs, à confirmer » calculés avec un taux fictif tiré de la configuration, arrondis au franc le plus proche, toujours renvoyés avec un indicateur `indicative: true`.
* Référence de transfert unique tirée d'une séquence PostgreSQL, avec un préfixe configurable : `IFK-DEMO-0001` en démo.
* Pays au format ISO (`TD`, `CM`). Les corridors et les canaux sont décrits en données (module `collection`), pas en dur dans le code, pour pouvoir ajouter d'autres corridors plus tard.

### Esquisse du modèle de données

Simple esquisse pour fixer le découpage. Le modèle détaillé (champs, contraintes, statuts) sera décidé dans l'ADR 0002.

| Table | Contenu principal | Module |
|---|---|---|
| `app_user` | e-mail, téléphone, nom, hash du mot de passe, rôle | identity |
| `refresh_token` | utilisateur, hash du jeton, expiration, révocation | identity |
| `kyc_file` | client (1:1), statut, identité, contact, pièce, décision et motif, version | kyc |
| `kyc_document` | dossier KYC (N:1), face recto ou verso, fichier | kyc |
| `kyc_status_history` | dossier, ancien et nouveau statut, acteur, motif, date | kyc |
| `transfer` | référence unique, émetteur, origine, destination, montant, frais indicatifs, bénéficiaire (nom, téléphone, pays, mode de réception, coordonnées en jsonb), statut, motif, version | transfer |
| `deposit_proof` | transfert (N:1), fichier, référence déclarée, date du dépôt, décision et motif | transfer |
| `transfer_status_history` | transfert, ancien et nouveau statut, acteur, motif, date | transfer |
| `collection_point` | pays, canal (banque, partenaire, Mobile Money « à venir »), libellé, coordonnées fictives, actif ou non | collection |
| `stored_file` | propriétaire, nom d'origine, type, taille, empreinte, clé de stockage | document |
| `notification` | destinataire, type, paramètres (jsonb), date de lecture, date de création | notification |
| `event_publication` | registre d'événements de Spring Modulith | technique |

### Profil démo

* Le profil Spring `demo` charge au démarrage, s'ils sont absents :
  * les comptes démo : client Amina D. (Tchad, KYC en attente), client Jean M. (Cameroun, KYC validé), un opérateur et un admin ;
  * les transferts IFK-DEMO-0001 (5 000 000 XAF, Tchad → Cameroun, Payé) et IFK-DEMO-0002 (1 500 000 XAF, Cameroun → Tchad, En attente de dépôt) ;
  * les points de collecte « Banque partenaire, compte de démonstration » et « Point de collecte partenaire, démo ».
* `POST /api/v1/admin/demo/reset` (rôle `ADMIN`) remet tout à l'état initial :
  * il n'existe que si le profil `demo` est actif **et** que le réglage `IFRIK_DEMO_RESET_ENABLED=true` est posé ; il faut donc deux actions volontaires pour l'activer ;
  * dans une seule transaction, il vide (TRUNCATE ... CASCADE) les tables métier, les jetons de rafraîchissement et le registre d'événements, puis recharge le jeu de démo ;
  * après la validation de la transaction, il vide le dossier des fichiers ;
  * tous les utilisateurs doivent ensuite se reconnecter.
* Les mots de passe des comptes démo viennent de variables d'environnement (`IFRIK_DEMO_CLIENT_PASSWORD`, `IFRIK_DEMO_OPERATOR_PASSWORD`, `IFRIK_DEMO_ADMIN_PASSWORD`) **sans valeur par défaut** : en profil `demo`, l'application refuse de démarrer si l'une manque. Le VPS est public, donc un mot de passe admin par défaut permettrait à n'importe qui d'effacer la démo.

### Exécution et déploiement

* `Dockerfile` en plusieurs étapes : build Maven, puis image JRE 25 légère lancée avec un utilisateur non root.
* `docker-compose.yml` avec les services `api` et `postgres`, un volume `ifrik-files` pour les fichiers et un volume pour les données PostgreSQL.
* Sur le VPS : le même Compose, plus Caddy en reverse proxy pour le HTTPS automatique devant l'API. L'API lit les en-têtes transmis par le proxy (`server.forward-headers-strategy=framework`) pour connaître la vraie adresse IP du client (utile pour la limitation du login) et le schéma HTTPS.
* Configuration par variables d'environnement : connexion à la base, clés JWT, origines CORS (`IFRIK_CORS_ALLOWED_ORIGINS`), dossier de stockage, profil actif, réglages du profil démo. Un fichier `.env.example` documente la liste ; le vrai `.env` n'est jamais versionné.

### Qualité et observabilité

* Tests : JUnit 5 et Spring Boot Test, Testcontainers pour tester sur un vrai PostgreSQL, un test Spring Modulith qui vérifie les frontières des modules, et des tests d'API qui rejouent les scénarios S1 à S5 du CDC.
* Spring Boot Actuator : seuls `health` et `info` sont exposés.
* Logs structurés en JSON (support natif de Spring Boot), avec l'identifiant de l'utilisateur et la référence du transfert dans le contexte quand ils existent.

## Consequences

**Ce qu'on gagne**
* Un seul service à lancer, tester et déployer, avec des frontières de modules vérifiées automatiquement.
* Une API utilisable telle quelle par le front web aujourd'hui et par une appli mobile demain.
* Un chemin clair vers la production : stockage S3, fournisseur d'identité externe et hébergement différent sont des changements localisés, pas des réécritures.
* Des démos rejouables à volonté grâce à la remise à zéro.

**Ce qu'on accepte**
* Un JWT d'accès reste valable jusqu'à son expiration, même après un logout (15 minutes au plus). Acceptable en démo ; à revoir si une révocation immédiate devient nécessaire.
* Le disque local limite l'API à une seule instance. Passer à plusieurs instances impose d'abord le stockage S3.
* Le VPS est à administrer : mises à jour, sauvegardes de PostgreSQL et du volume des fichiers.
* Le front gère lui même la conservation des jetons et le polling.
* Avec le code d'abord, le contrat change dès que le code change : il faut publier la spec à chaque build et surveiller les changements qui cassent le front.
* Spring Modulith impose une discipline de packages dès le premier jour.

**Risque à garder en tête**
* Rien dans cette stack ne vaut conformité réglementaire (politique KYC, conservation des données, séparation des tâches). La stack permet de les mettre en place, mais ces règles restent à décider avec les associés (section 14 du CDC).

## Follow-up

* **ADR 0002** : modèle de données détaillé et machines à états KYC et transfert (faut il un statut Brouillon côté serveur, quels statuts d'exception, qui déclenche chaque transition).
* **ADR 0005** (numéro 0003 à l'origine) : surface de l'API écran par écran (C01 à C08, B01 à B05) et matrice des autorisations.
* **`/audit`** : créer `AGENTS.md` avec les conventions de cette stack, pour que les étapes suivantes s'appuient dessus.
* **`/roadmap`** : découper le backend en fonctionnalités livrables, dans l'ordre des scénarios S1 à S5.
* Avant toute production : jeton de rafraîchissement en cookie HttpOnly pour le web, stockage S3, analyse antivirus et nettoyage des fichiers envoyés (PDF notamment), rotation des clés JWT sans coupure, compteurs de limitation partagés si plusieurs instances, revue de sécurité, sauvegardes, hébergement conforme, et décisions de la section 14 du CDC.
* Au démarrage du code, vérifier sur spring.io la dernière version stable de Spring Boot 4.x et de Spring Modulith.

## References

**Sources du projet**
* Cahier des charges fonctionnel IFRIK, maquette interactive, v1.0 du 11 novembre 2026 (sections 2, 3, 6, 7, 8, 10, 11, 13, 14).
* Choix faits couche par couche avec l'équipe le 9 décembre 2026.

**Pratiques**
* Monolithe modulaire avec modules vérifiés (Spring Modulith).
* API sans état avec jetons porteurs, vérifiés en mode OAuth2 resource server.
* Erreurs d'API au format Problem Details (RFC 9457).
* Schéma de base versionné (migrations Flyway), tests d'intégration sur une vraie base (Testcontainers).
* Montants monétaires en entiers dans l'unité de la devise.

**Liens (vérifiés le 9 décembre 2026)**
* [Spring Boot 4.1.0 available now](https://spring.io/blog/2026/06/10/spring-boot-4/)
* [Spring Boot 4.2.0 RC1 available now](https://spring.io/blog/2026/10/23/spring-boot-4-2-0-RC1-available-now/)
* [Spring Boot 4.2 system requirements](https://docs.spring.io/spring-boot/4.2/system-requirements.html)
* [Spring Modulith 2.0 GA](https://spring.io/blog/2025/11/21/spring-modulith-2-0-ga-1-4-5-and-1-3-11-released/)
* [Spring Modulith reference documentation](https://docs.spring.io/spring-modulith/reference/2.0/)
* [Oracle Java SE Support Roadmap](https://www.oracle.com/technetwork/java/java-se-support-roadmap.html)
* [springdoc-openapi (README : v3 pour Spring Boot 4)](https://github.com/springdoc/springdoc-openapi)
* [Spring Security, OAuth 2.0 Resource Server JWT](https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html)
* [Spring Framework, Error Responses (RFC 9457)](https://docs.spring.io/spring-framework/reference/web/webmvc/mvc-ann-rest-exceptions.html)
* [Bundling React (Vite) with Spring Boot](https://hn.jakechampion.name/reader/https://www.jessym.com/articles/bundling-react-vite-with-spring-boot) (option d'interface embarquée, écartée)
