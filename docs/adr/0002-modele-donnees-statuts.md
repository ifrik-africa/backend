# 0002. Modèle de données et cycles de statuts KYC et transfert

**Status**: Accepted
**Date**: 2026-12-09
**Mode**: FEATURE
**Modifié par**: [0003](0003-identite-keycloak.md) (plus de `refresh_token` ni de mot de passe en base), [0004](0004-agences-uv.md) (agences, UV, dépôt et retrait au guichet) et [0006](0006-guichet-agent.md) (guichet, KYC valable jusqu'à l'expiration de la pièce).
**Dépend de**: [0001. Stack et architecture du backend](0001-stack-architecture-backend.md)
**Source**: Cahier des charges fonctionnel IFRIK v1.0 du 11 novembre 2026, sections 3, 4, 6, 7, 8 et 11.

## Summary

Cet ADR fixe **ce que le backend IFRIK stocke** et **comment les dossiers évoluent**. Le dossier KYC (vérification d'identité) peut être enregistré en brouillon, accepte uniquement la CNI recto et verso, et son rejet est définitif. Un transfert est d'abord chiffré par un devis qui ne crée rien, puis il naît directement « En attente de dépôt » avec une référence unique, des frais figés (un pourcentage fictif par sens, ajouté au montant) et une copie figée du bénéficiaire. Le client choisit librement le sens Tchad → Cameroun ou l'inverse. Seul un opérateur confirme un dépôt, fait avancer le transfert jusqu'à « Payé », annule après justificatif ou rejette. Chaque action est inscrite dans un journal avec son auteur. Les notes de l'opérateur restent internes, mais les motifs de refus sont montrés au client. Le modèle tient en 16 tables réparties dans les modules de l'ADR 0001.

## Context

* L'ADR 0001 a fixé la stack : Spring Boot 4, Java 25, PostgreSQL, Spring Data JPA, Flyway, Spring Modulith, et une esquisse de tables. Il renvoyait le détail du modèle et des statuts à cet ADR.
* Le CDC propose des statuts « à valider lors du cadrage métier » (§7) et laisse plusieurs règles ouvertes : annulation, rejet, frais, pièces acceptées, délais. Ces règles ont été tranchées une par une avec l'équipe le 9 décembre 2026.
* Le Tchad et le Cameroun utilisent tous deux le franc CFA (XAF) : aucun change de devise.
* Seul le profil « particulier » est ouvert. Le profil « entreprise » est une évolution possible (CDC §6.1).
* Tout reste fictif : aucun vrai paiement, aucune vraie pièce d'identité.
* Aucune roadmap n'existe encore. Les surfaces d'API (endpoints écran par écran) sont l'objet de l'ADR 0003 ; cet ADR fixe le modèle et les règles que ces endpoints appliqueront.

## Requirements

| ID | Critère d'acceptation |
|---|---|
| AC-1 | Un client peut enregistrer un dossier KYC incomplet (`DRAFT`), le reprendre plus tard et y joindre ses pièces. |
| AC-2 | La soumission KYC est refusée, avec la liste des problèmes, si un champ obligatoire manque, si la CNI recto ou verso manque, si la CNI est expirée, si le client a moins de 18 ans ou si un consentement requis manque. |
| AC-3 | Seul un opérateur fait passer un dossier `SUBMITTED` à `VALIDATED`, `COMPLEMENT_REQUESTED` ou `REJECTED`. Le motif est obligatoire pour les deux derniers. |
| AC-4 | En `COMPLEMENT_REQUESTED`, le client voit le motif, corrige ses champs ou remplace ses pièces, puis resoumet. En `VALIDATED` et `REJECTED`, le dossier est verrouillé ; `REJECTED` est définitif. |
| AC-5 | Un compte se connecte par e-mail ou par téléphone ; l'e-mail (sans tenir compte de la casse) et le téléphone (format international) sont uniques. |
| AC-6 | Le devis calcule frais = montant × taux du corridor, arrondi au franc, et total à déposer = montant + frais, sans rien créer en base. Les frais sont marqués indicatifs. |
| AC-7 | La création d'un transfert est refusée si le KYC n'est pas `VALIDATED` (code `KYC_NOT_VALIDATED`), si origine et destination sont identiques, si le corridor est inactif, si le montant est nul, négatif ou au dessus du plafond technique, si le mode de réception n'est pas disponible dans le pays de destination, ou si les coordonnées du bénéficiaire sont invalides. |
| AC-8 | Un transfert créé naît en `PENDING_DEPOSIT`, avec une référence unique et croissante (`IFK-DEMO-0001`), le taux et les frais figés et une copie figée du bénéficiaire. La demande de création porte le total vu dans le devis (`expectedTotalXaf`) : s'il ne correspond plus au calcul du moment, la création est refusée (409 `QUOTE_CHANGED`) et le client refait un devis. |
| AC-9 | Un même client peut créer des transferts dans les deux sens. Les instructions de dépôt sont celles du pays d'origine. |
| AC-10 | Seules les transitions de la table « Cycle du transfert » sont possibles, chacune par le rôle indiqué. Toute autre est refusée (`INVALID_STATUS_TRANSITION`) sans rien modifier. |
| AC-11 | Un justificatif refusé fait passer le transfert en `DEPOSIT_TO_COMPLETE` avec un motif visible ; le client peut en envoyer un nouveau. Tous les justificatifs successifs restent consultables. |
| AC-12 | Le client annule seul uniquement en `PENDING_DEPOSIT`. L'opérateur annule avant `PROCESSING` et rejette avant `PAID`, avec un motif obligatoire. Une annulation ou un rejet après confirmation des fonds (depuis `DEPOSIT_CONFIRMED` ou `PROCESSING`) signale « remboursement à prévoir (simulé) ». |
| AC-13 | Chaque action sur un dossier ou un transfert est journalisée avec son auteur, sa date et son motif. Le client ne voit que les entrées de visibilité `CLIENT` ; les notes `INTERNAL` ne sont visibles que des opérateurs et admins. |
| AC-14 | L'admin règle par pays la disponibilité de chaque mode de réception (`AVAILABLE` ou `COMING_SOON`). Mobile Money est disponible par défaut. Un mode `COMING_SOON` est listé mais refusé à la création. |
| AC-15 | Deux décisions concurrentes sur la même ressource : la seconde échoue (version périmée) et n'a aucun effet. |
| AC-16 | Le jeu de démo se charge conformément au modèle : Amina D. (KYC `SUBMITTED`), Jean M. (KYC `VALIDATED`), IFK-DEMO-0001 (`PAID`, avec un journal complet) et IFK-DEMO-0002 (`PENDING_DEPOSIT`), points de collecte, options et points de réception. |
| AC-17 | Chaque décision qui concerne le client (KYC décidé, justificatif refusé, dépôt confirmé, en traitement, payé, annulé ou rejeté par l'opérateur) crée exactement une notification, même si l'événement est livré deux fois. |
| AC-18 | Les files opérateur « KYC à traiter » (dossiers `SUBMITTED`, le plus ancien d'abord) et « Dépôts à vérifier » (transferts `PROOF_SUBMITTED`, triés par date d'envoi du justificatif), ainsi que les compteurs par statut, sont servis par des requêtes appuyées sur des index. |
| AC-19 | Le modèle des comptes permet la rotation des jetons de rafraîchissement par famille et la révocation d'une famille entière (ADR 0001), ainsi que la création de comptes opérateur par un admin. |
| AC-20 | Après une remise à zéro de la démo, la base, les fichiers et la séquence de référence reviennent exactement à l'état du jeu de démo : rejouer S1 recrée IFK-DEMO-0003. |

## Options considered

### Règles métier (choisies avec l'équipe)

| Question | Retenu | Écarté, et pourquoi |
|---|---|---|
| Brouillon KYC | Enregistré côté serveur | Envoi complet en une fois : une coupure réseau sur mobile fait tout perdre. |
| KYC rejeté | Rejet définitif | Nouveau dossier possible : brouille la différence avec « Complément demandé ». |
| Pièces acceptées | CNI recto et verso uniquement | Passeport, titre de séjour, permis : non retenus pour la démo. Le type de pièce reste un champ, pour en ajouter plus tard. |
| Identifiant de connexion | E-mail ou téléphone | E-mail seul ou téléphone seul : le téléphone est l'identifiant naturel localement, l'e-mail reste utile. |
| Brouillon de transfert | Devis sans création, puis création directe en `PENDING_DEPOSIT` | Brouillon en base : un statut et des règles en plus, et des références consommées par des transferts jamais confirmés. |
| Annulation | Client avant tout justificatif ; opérateur avant `PROCESSING` | Opérateur seul : plus de travail opérateur. Client jusqu'au dépôt confirmé : il pourrait annuler après avoir réellement versé. |
| Rejet | Opérateur, tant que le transfert n'est pas payé | Seulement avant confirmation des fonds : interdit de bloquer un transfert suspect découvert tard. |
| Sens du transfert | Libre, sans lien avec la résidence | Origine = résidence : il faudrait deux clients pour dérouler S1 et S2. |
| Formule des frais | Pourcentage fictif par corridor | Pourcentage avec minimum, grille par tranches : plus de paramétrage pour une démo. |
| Qui paie les frais | Ajoutés au montant | Déduits du montant : le bénéficiaire ne reçoit pas le montant saisi. |
| Bénéficiaire | Copié et figé dans chaque transfert | Carnet de bénéficiaires : une table et des écrans en plus, reporté. |
| Mobile Money en réception | Disponibilité réglable par l'admin, disponible par défaut | Toujours disponible ou toujours « à venir » : on perd la possibilité d'adapter la démo. |
| Commentaires opérateur | Notes internes ; motifs toujours visibles du client | Choix par commentaire, ou tout visible : risque d'exposer des remarques internes. |
| Séparation des tâches | Un opérateur peut tout faire en démo, auteur tracé | Quatre yeux dès maintenant : deux comptes opérateur nécessaires pour S1. |
| Expiration sans dépôt | Aucune en démo | Annulation automatique : le CDC ne fixe aucun délai (§14). |

### Choix techniques (recommandés)

| Question | Retenu | Écarté, et pourquoi |
|---|---|---|
| Stockage des statuts | `varchar` + contrainte `CHECK`, enum Java en `@Enumerated(STRING)` | Types enum PostgreSQL : chaque ajout de valeur demande une migration plus délicate. |
| Journal du transfert | Une table `transfer_event` (chronologie client, journal d'actions et notes internes) | Trois tables séparées : trois requêtes pour reconstituer une seule chronologie. |
| Moteur de statuts | Java simple (enum + table de transitions dans l'agrégat) | Spring Statemachine : lourd et peu utile pour deux cycles courts. |
| Liens entre modules | Par identifiant (UUID), avec clé étrangère en base mais sans association JPA | Associations JPA entre modules : casse les frontières vérifiées par Spring Modulith. |
| Idempotence | Clé et empreinte de la requête stockées avec la ressource, clé unique par utilisateur | Table d'idempotence générique : plus de code pour deux usages. La clé est conservée aussi longtemps que la ressource, ce qui est plus strict que la fenêtre de 24 heures de l'ADR 0001 et sans inconvénient, puisque le front génère une clé aléatoire (UUID) par action. |
| Ordre des journaux | Clé `bigint` auto incrémentée sur les tables de journal, tri par cette clé | Tri par date seule : plusieurs entrées écrites dans la même transaction ont la même date et sortiraient dans un ordre aléatoire. |

## Decision

On adopte le modèle de 16 tables et les deux cycles de statuts décrits dans **Feature design** ci-dessous. Les règles de transition vivent dans les agrégats `KycFile` et `Transfer`, en Java simple. Chaque action écrit une entrée de journal dans la même transaction et publie un événement métier. Les liens entre modules passent par des identifiants.

## Rationale

* **Les cycles sont courts et finis.** Deux tables de transitions en Java, testées exhaustivement (chaque statut croisé avec chaque action), sont plus lisibles et plus sûres qu'un moteur générique.
* **Figer ce qui a été montré au client.** Taux, frais, total et bénéficiaire sont copiés dans le transfert au moment de la création : si l'admin change un taux ou désactive un mode de réception, les transferts existants ne bougent pas, et le reçu reste exact. Le total vu dans le devis est renvoyé à la création : si un taux a changé entre les deux, le client est prévenu au lieu d'être engagé sur un autre montant.
* **Un journal unique par transfert.** La chronologie client (C08), le journal d'actions (§7) et les commentaires opérateur (B04) sont la même liste filtrée par visibilité : une seule source de vérité, une seule requête.
* **Le devis évite les brouillons orphelins.** Le récapitulatif et « Modifier » restent côté front ; la base ne contient que des transferts réellement confirmés. Les références sont uniques et croissantes ; un trou reste possible après une création qui échoue (une séquence PostgreSQL ne revient jamais en arrière), ce qui est sans conséquence.
* **Rejet KYC définitif, complément corrigeable.** Deux issues claires pour l'opérateur, faciles à expliquer aux associés, et proches des pratiques de conformité.
* **Auteur tracé sur chaque transition.** La séparation des tâches (CDC §14) pourra devenir une règle plus tard sans changer le modèle.
* **Référentiels en données.** Pays, corridors, points de collecte et modes de réception sont des lignes en base : ajouter un corridor ou un pays ne demande pas de code.

## Feature design

### Conventions

* Clés primaires : `uuid` générées par l'application, sauf les tables de journal (`kyc_status_history`, `transfer_event`) qui utilisent un `bigint` auto incrémenté (`generated always as identity`) pour garder un ordre stable.
* Dates d'horodatage : `timestamptz` en UTC. Dates métier (date de dépôt, âge, expiration) évaluées dans le fuseau `Africa/Douala` (UTC+1, le même au Tchad).
* Statuts et codes : `varchar` + `CHECK`.
* Montants : `bigint` en francs XAF entiers.
* Tables modifiables : colonne `version bigint` (verrou optimiste), plus `created_at` et `updated_at`.
* Les liens vers une table d'un autre module sont des clés étrangères en base, mais des simples identifiants côté Java.

### Modèle de données

**Module `identity`**

| Table | Colonnes | Contraintes |
|---|---|---|
| `app_user` | `id`, `email varchar(254)` (stocké en minuscules), `phone varchar(16)` (format E.164, ex. `+23566000000`), `display_name varchar(120)`, `password_hash varchar(100)`, `role` (`CLIENT`, `OPERATOR`, `ADMIN`), `enabled boolean`, `created_by uuid null` (admin qui a créé un opérateur), `created_at`, `updated_at`, `version` | `email` unique, `phone` unique |
| `refresh_token` | `id`, `user_id`, `family_id uuid`, `token_hash char(64)`, `issued_at`, `expires_at`, `consumed_at null`, `replaced_by uuid null`, `revoked_at null` | `token_hash` unique ; index sur `family_id` et sur `user_id` (révocation de tous les jetons d'un compte) ; FK `user_id` → `app_user` |

**Module `collection`** (référentiels)

| Table | Colonnes | Contraintes |
|---|---|---|
| `country` | `code char(2)` (clé), `name varchar(100)`, `phone_prefix varchar(5)`, `currency char(3)`, `active boolean` | |
| `corridor` | `id`, `origin_country`, `destination_country`, `fee_rate_bp int` (points de base : 150 = 1,5 %), `active boolean`, `version` | unique (`origin_country`, `destination_country`) ; `origin_country <> destination_country` ; `fee_rate_bp >= 0` |
| `collection_point` | `id`, `country`, `channel` (`BANK`, `PARTNER`, `MOBILE_MONEY`), `label varchar(150)`, `details jsonb` (coordonnées fictives), `availability` (`AVAILABLE`, `COMING_SOON`), `display_order int`, `version` | FK `country` |
| `payout_option` | `id`, `country`, `method` (`BANK_TRANSFER`, `CASH_PICKUP`, `MOBILE_MONEY`), `availability` (`AVAILABLE`, `COMING_SOON`), `config jsonb` (ex. opérateurs Mobile Money du pays), `version` | unique (`country`, `method`) |
| `payout_point` | `id`, `country`, `name varchar(150)`, `city varchar(100)`, `address varchar(200)`, `active boolean` | FK `country` |

**Module `document`**

| Table | Colonnes | Contraintes |
|---|---|---|
| `stored_file` | `id`, `owner_user_id`, `purpose` (`KYC_DOCUMENT`, `DEPOSIT_PROOF`), `original_name varchar(255)`, `content_type varchar(100)`, `size_bytes bigint`, `sha256 char(64)`, `storage_key varchar(100)`, `created_at` | `storage_key` unique ; FK `owner_user_id` |

**Module `kyc`**

| Table | Colonnes | Contraintes |
|---|---|---|
| `kyc_file` | `id`, `user_id`, `status` (`DRAFT`, `SUBMITTED`, `COMPLEMENT_REQUESTED`, `VALIDATED`, `REJECTED`), `profile_type` (`INDIVIDUAL`), `last_name varchar(100)`, `first_names varchar(150)`, `birth_date date`, `nationality char(2)`, `residence_country char(2)`, `phone varchar(16)`, `email varchar(254)`, `address_line varchar(200)`, `city varchar(100)`, `id_type` (`CNI`), `id_number varchar(50)`, `id_issue_date date`, `id_expiry_date date`, `status_reason text`, `submitted_at`, `decided_at`, `decided_by`, `created_at`, `updated_at`, `version` | `user_id` unique (un dossier par client) ; index (`status`, `submitted_at`) pour la file « KYC à traiter » ; champs d'identité nullables en base, leur présence est vérifiée à la soumission |
| `kyc_document` | `id`, `kyc_file_id`, `side` (`FRONT`, `BACK`), `stored_file_id`, `uploaded_at`, `replaced_at null` | `stored_file_id` unique ; unique (`kyc_file_id`, `side`) tant que `replaced_at` est vide (index partiel) |
| `kyc_consent` | `id`, `kyc_file_id`, `code varchar(50)`, `text_version varchar(20)`, `accepted_at` | unique (`kyc_file_id`, `code`, `text_version`) |
| `kyc_status_history` | `id bigint` (auto incrémenté), `kyc_file_id`, `from_status null`, `to_status`, `actor_user_id null`, `reason text`, `created_at` | index (`kyc_file_id`, `id`) ; lecture triée par `id` |

Les consentements requis (codes et versions de texte) sont une liste de configuration : leur contenu reste à définir (CDC §6.1).

**Module `transfer`**

| Table | Colonnes | Contraintes |
|---|---|---|
| `transfer` | `id`, `reference varchar(20)`, `sender_user_id`, `origin_country`, `destination_country`, `amount_xaf bigint`, `fee_rate_bp int`, `fee_xaf bigint`, `total_xaf bigint`, `status` (voir cycle), `status_reason text`, `refund_required boolean`, `payout_method`, `beneficiary_full_name varchar(150)`, `beneficiary_phone varchar(16)`, `beneficiary_country char(2)`, `payout_details jsonb`, `idempotency_key varchar(64) null`, `idempotency_request_hash char(64) null`, `paid_at null`, `created_at`, `updated_at`, `version` | `reference` unique ; `amount_xaf > 0` ; `fee_xaf >= 0` ; `total_xaf = amount_xaf + fee_xaf` ; `origin_country <> destination_country` ; `beneficiary_country = destination_country` ; unique (`sender_user_id`, `idempotency_key`) ; index (`sender_user_id`, `created_at`), (`status`, `created_at`) |
| `deposit_proof` | `id`, `transfer_id`, `stored_file_id`, `collection_point_id null`, `declared_reference varchar(100) null`, `deposit_date date`, `status` (`SUBMITTED`, `ACCEPTED`, `REFUSED`), `refusal_reason text`, `reviewed_by null`, `reviewed_at null`, `submitted_at`, `idempotency_key varchar(64) null`, `idempotency_request_hash char(64) null` | `stored_file_id` unique ; index unique partiel sur (`transfer_id`) `WHERE status = 'SUBMITTED'` (un seul justificatif en attente par transfert) ; index (`status`, `submitted_at`) pour la file « Dépôts à vérifier » ; unique (`transfer_id`, `idempotency_key`) |
| `transfer_event` | `id bigint` (auto incrémenté), `transfer_id`, `type` (`CREATED`, `STATUS_CHANGED`, `PROOF_SUBMITTED`, `PROOF_ACCEPTED`, `PROOF_REFUSED`, `NOTE`), `from_status null`, `to_status null`, `actor_user_id null` (vide = système), `message text`, `visibility` (`CLIENT`, `INTERNAL`), `created_at` | index (`transfer_id`, `id`) ; lecture triée par `id` |

Séquence PostgreSQL `transfer_reference_seq`. Référence = préfixe configurable (`ifrik.transfer.reference-prefix`, `IFK-DEMO` en démo) + numéro sur 4 chiffres au minimum.

`payout_details` selon le mode :

| Mode | Contenu obligatoire |
|---|---|
| `BANK_TRANSFER` | `bankName`, `accountNumber` |
| `CASH_PICKUP` | `payoutPointId` (point actif du pays de destination), plus une copie de son nom et de sa ville |
| `MOBILE_MONEY` | `operator` (présent dans `payout_option.config` du pays), `walletPhone` (indicatif du pays de destination) |

**Module `notification`**

| Table | Colonnes | Contraintes |
|---|---|---|
| `notification` | `id`, `recipient_user_id`, `type varchar(50)`, `params jsonb`, `event_id uuid`, `read_at null`, `created_at` | unique (`event_id`, `recipient_user_id`) ; index (`recipient_user_id`, `created_at`) |

Plus la table `event_publication` du registre d'événements de Spring Modulith, créée par une migration Flyway qui recopie à l'identique le script PostgreSQL fourni par le module `spring-modulith-events-jdbc` de la version utilisée (l'initialisation automatique du schéma par Modulith est désactivée).

**Données de référence dans les migrations.** `V2__collection` insère les pays `TD` et `CM`, les deux corridors avec un taux par défaut de 150 points de base, et les `payout_option` des deux pays. Ce sont des paramètres de structure, présents dans tous les environnements, et non des données de démo : l'ADR 0001 (« aucune donnée de démo dans les migrations ») reste respecté. Les points de collecte, les points de retrait, les comptes et les transferts fictifs viennent du seul profil `demo`.

**Non stockés** : le reçu simulé (calculé à partir d'un transfert `PAID`), les compteurs du tableau de bord opérateur (requêtes d'agrégat), le statut « Non soumis » (absence de dossier KYC).

### Cycle du dossier KYC

| Transition | Qui | Condition |
|---|---|---|
| (aucun dossier) → `DRAFT` | client | premier enregistrement |
| `DRAFT` → `DRAFT` | client | modification des champs, ajout ou remplacement de pièces |
| `DRAFT` → `SUBMITTED` | client | contrôles de soumission (AC-2) |
| `SUBMITTED` → `VALIDATED` | opérateur | final, dossier verrouillé |
| `SUBMITTED` → `COMPLEMENT_REQUESTED` | opérateur | motif obligatoire |
| `COMPLEMENT_REQUESTED` → `COMPLEMENT_REQUESTED` | client | correction des champs, remplacement de pièces |
| `COMPLEMENT_REQUESTED` → `SUBMITTED` | client | contrôles de soumission (AC-2) |
| `SUBMITTED` → `REJECTED` | opérateur | motif obligatoire, final |

Contrôles de soumission : nom, prénoms, date de naissance, nationalité, pays de résidence, téléphone, e-mail, adresse, ville, numéro de CNI et date d'expiration présents ; une pièce active `FRONT` et une `BACK` ; date d'expiration postérieure à aujourd'hui ; 18 ans révolus ; tous les consentements requis acceptés dans leur version courante. Les erreurs sont toutes renvoyées ensemble, champ par champ.

Remplacer une pièce marque l'ancienne `replaced_at` : elle reste visible des opérateurs dans l'historique.

### Cycle du transfert

| Transition | Qui | Condition |
|---|---|---|
| (devis confirmé) → `PENDING_DEPOSIT` | client | contrôles de création (AC-7) |
| `PENDING_DEPOSIT` → `PROOF_SUBMITTED` | client | justificatif, date du dépôt (pas dans le futur, pas avant la création), référence facultative |
| `PROOF_SUBMITTED` → `DEPOSIT_CONFIRMED` | opérateur | le justificatif en cours passe `ACCEPTED` |
| `PROOF_SUBMITTED` → `DEPOSIT_TO_COMPLETE` | opérateur | le justificatif passe `REFUSED`, motif obligatoire et visible du client |
| `DEPOSIT_TO_COMPLETE` → `PROOF_SUBMITTED` | client | nouveau justificatif |
| `DEPOSIT_CONFIRMED` → `PROCESSING` | opérateur | |
| `PROCESSING` → `PAID` | opérateur | paiement simulé, `paid_at` renseigné, final |
| `PENDING_DEPOSIT` → `CANCELLED` | client | motif facultatif, final |
| `PENDING_DEPOSIT`, `PROOF_SUBMITTED`, `DEPOSIT_TO_COMPLETE`, `DEPOSIT_CONFIRMED` → `CANCELLED` | opérateur | motif obligatoire, final ; `refund_required = true` si le statut de départ était `DEPOSIT_CONFIRMED` |
| tout statut sauf `PAID`, `CANCELLED`, `REJECTED` → `REJECTED` | opérateur | motif obligatoire, final ; `refund_required = true` si le statut de départ était `DEPOSIT_CONFIRMED` ou `PROCESSING` |

Lors d'une annulation ou d'un rejet, un justificatif encore `SUBMITTED` passe `REFUSED` avec le même motif, pour qu'aucun justificatif ne reste en attente sur un transfert clos. Ce refus automatique fait partie de l'annulation ou du rejet : il ne crée ni entrée de journal séparée, ni événement `DepositProofRefused`, ni notification en plus (AC-17).

**Création et idempotence, dans l'ordre :**
1. Si la requête porte un `Idempotency-Key` déjà connu pour ce client : même empreinte de requête (SHA 256 du corps normalisé), on renvoie le transfert existant ; empreinte différente, on refuse (422 `IDEMPOTENCY_KEY_REUSED`).
2. Sinon, on recalcule le devis ; si le total diffère de `expectedTotalXaf`, on refuse (409 `QUOTE_CHANGED`).
3. On insère. Si deux requêtes identiques arrivent en même temps, la contrainte unique (`sender_user_id`, `idempotency_key`) fait échouer la seconde : on l'intercepte et on renvoie le transfert créé par la première.

Le même mécanisme s'applique à l'envoi d'un justificatif, avec la contrainte unique (`transfer_id`, `idempotency_key`).

Correspondance avec les libellés du CDC : `PENDING_DEPOSIT` = En attente de dépôt, `PROOF_SUBMITTED` = Justificatif soumis, `DEPOSIT_TO_COMPLETE` = Dépôt à compléter, `DEPOSIT_CONFIRMED` = Dépôt confirmé (« Fonds confirmés »), `PROCESSING` = En traitement, `PAID` = Payé, `CANCELLED` = Transfert annulé, `REJECTED` = Transfert rejeté. Les libellés sont gérés par le front.

### Journal et visibilité

| Action | Entrée | Visibilité |
|---|---|---|
| Création, changement de statut, justificatif envoyé, accepté ou refusé | `transfer_event` avec ancien et nouveau statut et motif | `CLIENT` |
| Note libre d'un opérateur | `transfer_event` de type `NOTE` | `INTERNAL` |
| Toute transition KYC | `kyc_status_history` | motif visible du client ; auteur visible des opérateurs seulement |

L'auteur d'une entrée `CLIENT` est montré au client comme « vous » ou « IFRIK », jamais avec le nom de l'opérateur.

### Événements et notifications

| Événement publié | Notification au client |
|---|---|
| `KycSubmitted` | non |
| `KycValidated`, `KycComplementRequested`, `KycRejected` | oui |
| `TransferCreated`, `DepositProofSubmitted` | non |
| `DepositProofRefused`, `DepositConfirmed`, `TransferProcessing`, `TransferPaid` | oui |
| `TransferCancelled` | oui si annulé par un opérateur |
| `TransferRejected` | oui |

Chaque événement porte un `eventId` (UUID) généré au moment où il est publié. Le registre de Spring Modulith sérialise l'événement avec cet identifiant : une relivraison transporte donc le même `eventId`. L'écouteur l'enregistre dans `notification.event_id`, et la contrainte unique (`event_id`, `recipient_user_id`) empêche tout doublon (AC-17).

### Règles de calcul et de validation

* Frais : `fee_xaf = (amount_xaf × fee_rate_bp + 5 000) / 10 000` en arithmétique entière, soit un arrondi au franc le plus proche. `total_xaf = amount_xaf + fee_xaf`.
* Plafond technique : `IFRIK_TRANSFER_MAX_AMOUNT` (ADR 0001). Les vrais plafonds métier ne sont pas fixés.
* Téléphones au format E.164 ; le téléphone du bénéficiaire commence par l'indicatif du pays de destination (`+235` Tchad, `+237` Cameroun).
* E-mail comparé sans tenir compte de la casse.
* Éligibilité : le module `transfer` interroge l'API publique du module `kyc` (`isValidated(userId)`) au moment de la création.

### Modèle de sécurité

* Un client n'agit que sur son propre dossier KYC, ses transferts, ses justificatifs, ses fichiers et ses notifications. Une ressource d'un autre client répond 404, pour ne pas révéler son existence.
* Les opérateurs et admins voient tous les dossiers et transferts. Seul l'admin règle les référentiels (corridors, points de collecte, modes et points de réception) et crée des comptes opérateur.
* Chaque transition vérifie le rôle de l'appelant d'après les tables de cycle ci-dessus, en plus de la règle d'URL.
* Toute action de changement de statut exige la `version` lue par l'appelant (ADR 0001).

### Cas limites

| Cas | Comportement |
|---|---|
| Deux opérateurs décident en même temps | Le second reçoit 409 (version périmée), rien n'est modifié (AC-15). |
| Deux envois de justificatif simultanés | L'index partiel n'en laisse passer qu'un ; l'autre reçoit 409. |
| Double clic sur « Confirmer le transfert » | La clé d'idempotence renvoie le transfert déjà créé. |
| Taux de corridor modifié après création | Le transfert garde son taux et ses frais figés. |
| Mode de réception passé `COMING_SOON` après création | Le transfert garde son mode ; seules les nouvelles créations sont refusées. |
| Client dont la CNI expire après validation | Plus de nouveau transfert (`KYC_EXPIRED`) ; le dossier se met à jour avec une pièce valable (ADR 0006). |
| Transfert annulé ou rejeté après confirmation des fonds | `refund_required = true`, message « remboursement à prévoir (simulé) » visible du client. |
| Taux modifié entre le devis et la confirmation | 409 `QUOTE_CHANGED` ; le client refait un devis et voit le nouveau total. |
| Même clé d'idempotence, contenu différent | 422 `IDEMPOTENCY_KEY_REUSED`, rien n'est créé. |
| Justificatif envoyé hors des statuts permis | `INVALID_STATUS_TRANSITION`, aucun fichier conservé (nettoyage de l'ADR 0001). |

### Jeu de démo (profil `demo`)

* Amina D. : cliente, résidente au Tchad, KYC `SUBMITTED` (prêt pour la validation en direct de S1).
* Jean M. : client, résident au Cameroun, KYC `VALIDATED`.
* IFK-DEMO-0001 : Jean M., 5 000 000 XAF, Tchad → Cameroun, `PAID`, avec un journal complet de la création au paiement et un justificatif accepté.
* IFK-DEMO-0002 : Jean M., 1 500 000 XAF, Cameroun → Tchad, `PENDING_DEPOSIT`.
* Les deux transferts de démo sont rattachés à Jean M., car Amina n'a pas encore de KYC validé. Le transfert créé en direct pendant S1 recevra donc la référence IFK-DEMO-0003 (la séquence est recalée après le chargement).
* Points de collecte : « Banque partenaire, compte de démonstration » et « Point de collecte partenaire, démo » dans chaque pays ; Mobile Money en collecte `COMING_SOON`.
* Réception : virement, retrait cash et Mobile Money `AVAILABLE` dans les deux pays ; opérateurs Mobile Money fictifs par pays ; deux points de retrait fictifs par pays.
* Fichiers : des images « SPÉCIMEN DÉMO » (CNI recto, CNI verso, bordereau de dépôt) sont livrées dans `src/main/resources/demo/` et écrites via `FileStorage`, pour que les dossiers et justificatifs de démo aient de vrais fichiers à afficher.
* Comptes : mots de passe lus dans les variables `IFRIK_DEMO_*_PASSWORD` (ADR 0001).

**Remise à zéro sans casser les frontières des modules :**
* Le module `shared` définit une interface `DemoResettable`. Chaque module qui possède des données fournit sa propre implémentation, active seulement avec le profil `demo`, qui vide ses tables à lui.
* Le module `demo` appelle toutes ces implémentations dans une seule transaction, dans l'ordre inverse des dépendances, puis recharge le jeu par les API publiques des modules.
* Le module `collection` remet aussi ses paramètres de référence à leurs valeurs par défaut (taux à 150 points de base, disponibilités d'origine) au lieu de vider ses tables.
* Le module `transfer` recale la séquence : `setval('transfer_reference_seq', 2, true)`, pour que le prochain transfert soit IFK-DEMO-0003.
* Les jetons de rafraîchissement et le registre d'événements sont vidés. Le rechargement réécrit les spécimens sous de nouvelles clés. Après la validation de la transaction, le nettoyage des fichiers orphelins de l'ADR 0001 est lancé sans délai d'âge : il efface tous les anciens fichiers, qui n'ont plus de ligne en base (AC-20).

### Critical test scenarios

| Scénario | Vérifie |
|---|---|
| Matrice complète : chaque statut de transfert croisé avec chaque action et chaque rôle | AC-10, AC-12 |
| Matrice KYC : chaque statut croisé avec chaque action et chaque rôle | AC-3, AC-4 |
| Soumission KYC avec chaque contrôle en échec, puis tous ensemble | AC-2 |
| S1 au niveau service : KYC soumis, validé, devis, création TD → CM 5 000 000 XAF, justificatif, confirmation, traitement, payé, notifications | AC-1, AC-3, AC-6, AC-8, AC-13, AC-17 |
| S2 : le même client crée CM → TD 1 500 000 XAF, instructions du Cameroun | AC-9 |
| S3 : complément demandé, remplacement du verso, resoumission, validation | AC-4 |
| S4 : justificatif refusé, motif visible, nouvel envoi accepté, les deux justificatifs consultables | AC-11 |
| Création refusée pour chaque règle de AC-7, dont KYC non validé | AC-7 |
| Calcul des frais sur des montants limites (1 XAF, arrondis à 0,5 franc, plafond) | AC-6 |
| Deux confirmations concurrentes du même dépôt | AC-15 |
| Événement livré deux fois : une seule notification | AC-17 |
| Mode `COMING_SOON` refusé à la création, accepté une fois repassé `AVAILABLE` | AC-14 |
| Références uniques sous création concurrente | AC-8 |
| Notes internes absentes de la vue client | AC-13 |
| Connexion par e-mail en majuscules et par téléphone ; doublons refusés | AC-5 |
| Chargement du jeu de démo puis vérification de chaque état attendu | AC-16 |
| Taux modifié entre devis et création : 409 `QUOTE_CHANGED` | AC-8 |
| Même clé d'idempotence avec un autre contenu : 422 ; deux requêtes identiques simultanées : un seul transfert | AC-8 |
| Annulation opérateur depuis `DEPOSIT_CONFIRMED` : `refund_required` vrai, une seule notification, justificatif en attente refusé sans notification en plus | AC-12, AC-17 |
| Files opérateur dans le bon ordre, compteurs exacts après S1 | AC-18 |
| Rotation d'un jeton de rafraîchissement, réutilisation hors fenêtre de grâce : famille révoquée | AC-19 |
| Remise à zéro après S1 : état du jeu de démo retrouvé, fichiers orphelins effacés, S1 rejoué crée IFK-DEMO-0003 | AC-20 |

## Build plan

Approche de construction : aucune n'est encore enregistrée (pas de roadmap). Par défaut, on construit **en tranches de bout en bout** : migration, entité, règles et tests pour un module, avant de passer au suivant. Les endpoints REST viendront avec l'ADR 0003. Prérequis : le squelette du projet décrit par l'ADR 0001 existe.

| # | Tâche | AC |
|---|---|---|
| 1 | Migrations Flyway, une par module, dans l'ordre des dépendances : `V1__identity`, `V2__collection` (avec les lignes de référence `TD`, `CM`, les deux corridors à 150 points de base et les `payout_option`), `V3__document`, `V4__kyc`, `V5__transfer` (avec `transfer_reference_seq`), `V6__notification`, `V7__modulith_events` | AC-5, AC-8, AC-14 |
| 2 | Module `identity` : entité `AppUser`, recherche par e-mail ou téléphone, unicité, normalisation de l'e-mail et du téléphone ; stockage des jetons de rafraîchissement par famille (rotation, fenêtre de grâce, révocation de famille) ; création d'un compte opérateur par un admin | AC-5, AC-19 |
| 3 | Module `collection` : entités des référentiels, service de devis (calcul des frais), instructions de dépôt par pays d'origine, disponibilité des modes de réception et réglage admin | AC-6, AC-9, AC-14 |
| 4 | Module `document` : entité `StoredFile` reliée à l'interface `FileStorage` de l'ADR 0001 | AC-1, AC-11 (et AC-6 de l'ADR 0001) |
| 5 | Module `kyc` : agrégat `KycFile` avec sa table de transitions, brouillon, pièces avec remplacement, consentements, contrôles de soumission, décisions opérateur, `kyc_status_history`, événements, API publique `isValidated` | AC-1, AC-2, AC-3, AC-4, AC-13, AC-15 |
| 6 | Module `transfer` : création (éligibilité, validations, contrôle `expectedTotalXaf`, référence, figeage du taux, des frais et du bénéficiaire, idempotence en trois temps), table de transitions, justificatifs, annulation et rejet avec `refund_required`, `transfer_event`, événements | AC-7, AC-8, AC-9, AC-10, AC-11, AC-12, AC-13, AC-15 |
| 7 | Module `notification` : écouteur idempotent des événements (`eventId`), lecture et marquage comme lu | AC-17 |
| 8 | Module `backoffice` : files « KYC à traiter » et « Dépôts à vérifier », compteurs par statut, via les services de lecture publics de `kyc` et `transfer` | AC-18 |
| 9 | Module `demo` : spécimens de fichiers, chargement du jeu de démo, interface `DemoResettable` et ses implémentations par module, remise à zéro transactionnelle avec recalage de la séquence | AC-16, AC-20 |
| 10 | Tests : matrices de transitions, scénarios S1 à S4 au niveau service, concurrence, idempotence, remise à zéro, test de structure Spring Modulith | tous |

## Consequences

**Ce qu'on gagne**
* Des règles métier testables sans base ni HTTP : les tables de transitions sont du Java pur.
* Un historique exact et complet de chaque dossier et transfert, prêt pour un audit futur.
* Ajouter un corridor, un pays, un mode de réception ou un point de collecte se fait par des données, sans code.

**Ce qu'on accepte**
* Les champs d'identité KYC sont nullables en base (pour le brouillon) : leur complétude n'est garantie que par le code à la soumission.
* Un seul dossier KYC par client : si un jour un client rejeté doit pouvoir recommencer, il faudra lever la contrainte d'unicité.
* `payout_details` en jsonb : sa structure est validée par le code, pas par la base.
* Pas d'expiration automatique : des transferts `PENDING_DEPOSIT` peuvent rester ouverts indéfiniment en démo.
* La règle de rejet tardif crée un cas « remboursement à prévoir » qui n'est que signalé : aucun flux de remboursement n'existe.

**Risque à garder en tête**
* Ces statuts et règles restent une proposition pour la démo (CDC §7). La politique KYC, les plafonds, les délais et la séparation des tâches seront à revoir avec les associés et la conformité (CDC §14).

## Follow-up

* **ADR 0005** (numéro 0003 à l'origine) : endpoints écran par écran (C01 à C08, B01 à B05), formats des requêtes et réponses, et matrice des autorisations, en appliquant ce modèle.
* Définir le contenu des consentements KYC (codes, textes, versions) avec la conformité.
* À arbitrer avant la production : plafonds, délai d'expiration sans dépôt, autres pièces d'identité, profil entreprise, carnet de bénéficiaires, règle des quatre yeux, flux de remboursement.
* `/roadmap` pour suivre ce plan de build, puis `/develop` pour le coder.

## References

**Sources du projet**
* Cahier des charges fonctionnel IFRIK v1.0 (sections 3, 4, 6.1, 6.2, 6.3, 7, 8, 11 et 14).
* [ADR 0001. Stack et architecture du backend](0001-stack-architecture-backend.md).
* Règles tranchées couche par couche avec l'équipe le 9 décembre 2026.

**Pratiques**
* Agrégats qui portent leurs propres règles de transition (conception orientée domaine).
* Figer les données affichées au moment d'un engagement (taux, frais, bénéficiaire).
* Journal d'événements append only (on ajoute, on ne modifie jamais) pour la traçabilité.
* Idempotence des créations côté serveur.
* Montants en entiers dans l'unité de la devise ; le XAF n'utilise pas de sous unité.

**Liens (vérifiés le 9 décembre 2026)**
* [Spring Modulith reference documentation](https://docs.spring.io/spring-modulith/reference/2.0/)
* [Spring Modulith 2.0 GA](https://spring.io/blog/2025/11/21/spring-modulith-2-0-ga-1-4-5-and-1-3-11-released/)
