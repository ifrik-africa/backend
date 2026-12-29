# IFRIK, backend

API REST de la démonstration IFRIK : inscription et connexion, dossier KYC (vérification d'identité), transferts entre le Tchad et le Cameroun avec dépôt simulé, réseau de super partenaires et d'agents avec leurs comptes UV, guichet de l'agent (fiche client, KYC manuel, demande de transfert imprimée), portefeuille mobile du client, back-office opérateur, notifications et jeu de démonstration.

Les décisions sont dans `docs/adr/` : 0001 (pile technique et architecture), 0002 (modèle de données et cycles de statuts), 0003 (identité confiée à Keycloak), 0004 (super partenaires, agents, portefeuille et UV) et 0006 (guichet de l'agent). Ce code les applique.

## Pile technique

* Java 25, Spring Boot 4.2, Maven (wrapper `mvnw` fourni).
* PostgreSQL (19 en Docker), schéma géré par Flyway (`src/main/resources/db/migration`).
* Monolithe modulaire vérifié par Spring Modulith : `identity`, `collection`, `document`, `kyc`, `transfer`, `ledger`, `agency`, `wallet`, `counter`, `notification`, `backoffice`, `demo`, et `shared` (outils communs). Chaque module expose une petite API publique ; son code interne est dans son sous-paquet `internal`.
* Keycloak pour la connexion, les mots de passe et les jetons (OpenID Connect). L'API vérifie les jetons ; les rôles restent dans sa base.
* Erreurs au format Problem Details (RFC 9457) avec une propriété `code` stable et un texte `detail` en français.

## Démarrer en local

1. Copier `.env.example` en `.env`, puis remplir toutes les valeurs vides ainsi que `IFRIK_DB_PASSWORD`. `IFRIK_KEYCLOAK_CLIENT_SECRET` doit être une longue valeur aléatoire :

   ```powershell
   $b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [BitConverter]::ToString($b).Replace('-', '')
   ```

2. Si une base IFRIK d'une version antérieure existe, supprimer son volume (**toutes les données locales sont perdues**). Ses comptes n'existent pas dans Keycloak, dont la base n'est créée que sur un volume vide :

   ```powershell
   docker compose down -v
   ```

3. Lancer PostgreSQL, Keycloak et l'API avec Docker :

   ```powershell
   docker compose up -d --build
   ```

   Ou bien seulement PostgreSQL et Keycloak, puis l'API avec Maven (les variables de `.env` doivent être dans l'environnement) :

   ```powershell
   docker compose up -d postgres keycloak
   ```

   ```powershell
   .\mvnw.cmd spring-boot:run
   ```

L'API écoute sur `http://localhost:8080`. La documentation interactive est sur `http://localhost:8080/swagger-ui.html` et la spécification OpenAPI sur `/v3/api-docs`. La santé se lit sur `/actuator/health`. La console Keycloak est sur `http://localhost:8081` (compte `admin`).

Pour appeler l'API depuis Swagger : bouton « Authorize », client `ifrik-web`, puis connexion sur la page Keycloak. Le front fait de même avec une bibliothèque OpenID Connect (Authorization Code + PKCE) et l'émetteur `http://localhost:8081/realms/ifrik`.

Le fichier `.env` n'est jamais versionné. Le secret Keycloak et les mots de passe ne doivent jamais être écrits ailleurs.

## Profil de démonstration

Avec `SPRING_PROFILES_ACTIVE=demo`, l'API charge au premier démarrage le jeu fictif de l'ADR 0002 :

| Compte | Identifiant | Rôle | État |
|---|---|---|---|
| Amina D. | `amina.d@demo.ifrik.test` | client | KYC soumis, prêt pour la validation en direct |
| Jean M. | `jean.m@demo.ifrik.test` | client | KYC validé, portefeuille de 100 000 XAF |
| Marie K. | `marie.k@demo.ifrik.test` | cliente | KYC validé, portefeuille, marchand `100001` |
| Super partenaire Tchad (N'Djamena) | `partenaire.ndjamena@demo.ifrik.test` | super partenaire | 8 000 000 UV |
| Son agent (Moundou) | `agent.moundou@demo.ifrik.test` | agent | 2 000 000 UV, habilité à encaisser |
| Super partenaire Cameroun (Douala) | `partenaire.douala@demo.ifrik.test` | super partenaire | 8 000 000 UV |
| Son agent (Yaoundé) | `agent.yaounde@demo.ifrik.test` | agent | 1 900 000 UV, habilité à encaisser |
| Opérateur démo | `operateur@demo.ifrik.test` | opérateur | |
| Admin démo | `admin@demo.ifrik.test` | admin | |

Les mots de passe sont ceux de `IFRIK_DEMO_CLIENT_PASSWORD`, `IFRIK_DEMO_OPERATOR_PASSWORD`, `IFRIK_DEMO_AGENT_PASSWORD` (super partenaires et agents) et `IFRIK_DEMO_ADMIN_PASSWORD`. `IFRIK_DEMO_WALLET_PIN` est le code PIN des portefeuilles : 5 chiffres, ni identiques ni qui se suivent. Sans ces valeurs, l'API refuse de démarrer en profil demo.

Le jeu contient aussi IFK-DEMO-0001 (Jean M., 5 000 000 XAF, Tchad vers Cameroun, payé, journal complet) et IFK-DEMO-0002 (Jean M., 1 500 000 XAF, Cameroun vers Tchad, en attente de dépôt), les points de collecte fictifs, les points de retrait et les opérateurs Mobile Money fictifs. Le prochain transfert créé reçoit IFK-DEMO-0003.

### Recette du guichet

1. Avec l'agent de Moundou : créer un client, joindre le recto et le verso de sa CNI, consigner le contrôle d'identité.
2. Vérifier que l'agent ne peut pas approuver le dossier, puis le valider avec l'opérateur.
3. Saisir un transfert Tchad vers Cameroun en retrait d'espèces, imprimer la demande, se reconnecter, la retrouver et la réimprimer (« DUPLICATA »).
4. Avec le même agent, confirmer le montant reçu : la demande passe à « Encaissée, décaissement en attente d'autorisation ». Noter le code de retrait.
5. Avec l'agent de Yaoundé, constater que le paiement n'est pas disponible ; l'opérateur autorise le décaissement (`start-processing`) ; l'agent de Yaoundé paie avec le code.

Avec `IFRIK_DEMO_RESET_ENABLED=true`, l'admin peut remettre la démo à zéro par `POST /api/v1/admin/demo/reset`. Tout le monde doit alors se reconnecter.

## Tests

```powershell
.\mvnw.cmd test
```

Les tests d'intégration démarrent un PostgreSQL 19 avec Testcontainers (Docker requis). Sans Docker, ou en CI avec un service PostgreSQL, ils peuvent utiliser une base existante, vidée avant chaque test :

```powershell
$env:IFRIK_TEST_DB_URL = "jdbc:postgresql://localhost:5432/ifrik_test"; $env:IFRIK_TEST_DB_USER = "ifrik"; $env:IFRIK_TEST_DB_PASSWORD = "..."; .\mvnw.cmd test
```

Ils couvrent : les frontières entre modules, les matrices complètes de transitions KYC et transfert, le calcul des frais, les comptes et le contrôle des jetons, les échanges avec Keycloak (simulé), les super partenaires, les agents et les UV (droits, demandes, commissions, idempotence, concurrence, somme des soldes nulle), le portefeuille (PIN, dépôt, retrait, envoi, marchand, plafonds), le guichet (scénario de recette complet, habilitations, accès aux pièces, KYC unique et pièce expirée, duplicata), le KYC, les transferts de bout en bout (scénarios S1 et S4, idempotence en concurrence, conflits de version, remboursement à prévoir, notifications sans doublon) et le profil démo (jeu de données et remise à zéro).

## Carte de l'API (`/api/v1`)

| Domaine | Endpoints | Rôle |
|---|---|---|
| Inscription | `POST /auth/register` (connexion et jetons : Keycloak) | public |
| Profil | `GET /me` | connecté |
| Référentiels | `GET /countries`, `/corridors`, `/corridors/{id}/payout-methods` | connecté |
| KYC | `GET` et `PUT /kyc/me`, `POST /kyc/me/documents`, `DELETE /kyc/me/documents/{id}`, `POST /kyc/me/submit` | client |
| Transferts | `POST /transfers/quote`, `POST` et `GET /transfers`, `GET /transfers/{id}`, `/deposit-instructions`, `GET` et `POST /deposit-proofs`, `GET /receipt`, `POST /cancel` | client |
| Fichiers | `GET /files/{id}` | propriétaire, opérateur, admin ; super partenaire habilité pour les pièces KYC contrôlées par ses agents |
| Notifications | `GET /notifications`, `/notifications/unread-count`, `POST /notifications/{id}/read`, `/notifications/read-all` | connecté |
| Mon agence | `GET` et `PATCH /agency/me`, `/agency/uv-operations`, `GET` et `POST /agency/uv-requests`, `POST /agency/uv-returns`, `GET /agency/commissions`, `POST /agency/commission-payouts` | super partenaire, agent |
| Mes agents | `/super-partner/agents` (+ `/{id}`, `/{id}/uv-operations`), `POST /super-partner/uv-supplies`, `/super-partner/uv-requests` (+ `approve`, `reject`) | super partenaire |
| Fiche client et KYC au guichet | `GET /agent/clients?q=`, `POST /agent/clients`, `GET` et `PUT /agent/clients/{id}`, `POST /agent/clients/{id}/documents`, `/agent/clients/{id}/kyc-check` | agent |
| Demandes au guichet | `POST /agent/transfer-requests/quote`, `POST` et `GET /agent/transfer-requests`, `GET /agent/transfer-requests/{référence}`, `POST /agent/transfer-requests/{référence}/form` (PDF) | agent |
| Approbation KYC en agence | `/agency/kyc-files` (+ `validate`, `request-complement`, `reject`) | super partenaire habilité |
| Guichet | `/agent/wallets/lookup`, `/agent/wallets/deposits`, `/agent/wallets/withdrawals`, `/agent/transfers/{référence}` (+ `cash-in`, `cash-out`) | agent |
| Portefeuille | `/wallet`, `/wallet/pin`, `/wallet/operations`, `/wallet/transfers` (+ `quote`), `/wallet/payments` (+ `quote`), `/wallet/withdrawals` (+ `confirm`, `refuse`), `/wallet/ifrik-transfers/{id}/pay` | client |
| Réseau et UV | `/backoffice/agencies` (+ `/{id}/uv-operations`), `/backoffice/uv-position`, `/backoffice/uv-tariffs`, `POST /backoffice/super-partners/{id}/uv-issues`, `/backoffice/uv-requests` (+ `approve`, `reject`) | opérateur, admin |
| Service client | `/backoffice/wallets/{userId}` (+ `operations`, `reset-pin`), `/backoffice/merchants` | opérateur, admin |
| Back-office | `GET /backoffice/dashboard`, `/backoffice/clients`, `/backoffice/kyc-files` (+ `validate`, `request-complement`, `reject`), `/backoffice/transfers` (+ `confirm-deposit`, `reject-deposit`, `start-processing`, `mark-paid`, `cancel`, `reject`, `comments`, `receipt`, `deposit-proofs`) | opérateur, admin |
| Administration | `/admin/users`, `/admin/super-partners`, `PUT /admin/agencies/{id}/permissions`, `/admin/uv-tariffs/{id}`, `/admin/merchants`, `/admin/corridors/{id}`, `/admin/collection-points`, `/admin/payout-options/{id}`, `POST /admin/demo/reset` | admin |

Règles communes :

* Toute action qui change un statut exige la `version` lue par l'appelant ; une version périmée répond 409 `VERSION_CONFLICT`.
* La création d'un transfert et l'envoi d'un justificatif acceptent l'en-tête `Idempotency-Key` : la même requête rejouée renvoie la ressource déjà créée (200), une autre requête avec la même clé est refusée (422 `IDEMPOTENCY_KEY_REUSED`).
* Les ventes, envois et retours d'UV, les conversions de commissions, les dépôts, envois et paiements exigent `Idempotency-Key`. Le retrait d'un portefeuille est confirmé par le client avec son code PIN. Un retrait en agence exige le code de retrait à 8 chiffres, visible de l'émetteur seul.
* Le KYC est fait une seule fois, tant que la pièce est valable. Ensuite, `KYC_EXPIRED` bloque les nouveaux transferts jusqu'à la mise à jour du dossier.
* Celui qui contrôle une identité au guichet n'approuve jamais le dossier : c'est un opérateur, un admin ou le super partenaire habilité (`KYC_APPROVAL`).
* Un encaissement au guichet exige l'habilitation `CASH_COLLECTION` et le montant réellement reçu (`receivedXaf`), égal au total.
* Un client créé au guichet n'a pas de compte en ligne : son `email` est vide.
* Un client qui demande la ressource d'un autre client reçoit 404.
* Les montants sont en francs CFA (XAF), entiers. Les frais sont toujours indicatifs.
