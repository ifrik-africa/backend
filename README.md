# IFRIK, backend

API REST de la démonstration IFRIK : inscription et connexion, dossier KYC (vérification d'identité), transferts entre le Tchad et le Cameroun avec dépôt simulé, back-office opérateur, notifications et jeu de démonstration.

Les décisions sont dans `docs/adr/` : l'ADR 0001 (pile technique et architecture) et l'ADR 0002 (modèle de données et cycles de statuts). Ce code les applique.

## Pile technique

* Java 25, Spring Boot 4.2, Maven (wrapper `mvnw` fourni).
* PostgreSQL (19 en Docker), schéma géré par Flyway (`src/main/resources/db/migration`).
* Monolithe modulaire vérifié par Spring Modulith : `identity`, `collection`, `document`, `kyc`, `transfer`, `notification`, `backoffice`, `demo`, et `shared` (outils communs). Chaque module expose une petite API publique ; son code interne est dans son sous-paquet `internal`.
* Jetons d'accès JWT signés en RS256 (15 minutes), jetons de rafraîchissement opaques (7 jours) avec rotation.
* Erreurs au format Problem Details (RFC 9457) avec une propriété `code` stable et un texte `detail` en français.

## Démarrer en local

1. Copier `.env.example` en `.env`, puis remplir `IFRIK_DB_PASSWORD` et les trois mots de passe `IFRIK_DEMO_*_PASSWORD`.
2. Générer les clés JWT dans ce fichier :

   ```powershell
   java scripts/GenerateJwtKeys.java .env
   ```

3. Lancer la base et l'API avec Docker :

   ```powershell
   docker compose up -d --build
   ```

   Ou bien seulement la base, puis l'API avec Maven :

   ```powershell
   docker compose up -d postgres
   ```

   ```powershell
   .\mvnw.cmd spring-boot:run
   ```

L'API écoute sur `http://localhost:8080`. La documentation interactive est sur `http://localhost:8080/swagger-ui.html` et la spécification OpenAPI sur `/v3/api-docs`. La santé se lit sur `/actuator/health`.

Le fichier `.env` n'est jamais versionné. Les clés JWT et les mots de passe ne doivent jamais être écrits ailleurs.

## Profil de démonstration

Avec `SPRING_PROFILES_ACTIVE=demo`, l'API charge au premier démarrage le jeu fictif de l'ADR 0002 :

| Compte | Identifiant | Rôle | État |
|---|---|---|---|
| Amina D. | `amina.d@demo.ifrik.test` | client | KYC soumis, prêt pour la validation en direct |
| Jean M. | `jean.m@demo.ifrik.test` | client | KYC validé |
| Opérateur démo | `operateur@demo.ifrik.test` | opérateur | |
| Admin démo | `admin@demo.ifrik.test` | admin | |

Les mots de passe sont ceux de `IFRIK_DEMO_CLIENT_PASSWORD`, `IFRIK_DEMO_OPERATOR_PASSWORD` et `IFRIK_DEMO_ADMIN_PASSWORD`. Sans eux, l'API refuse de démarrer en profil demo.

Le jeu contient aussi IFK-DEMO-0001 (Jean M., 5 000 000 XAF, Tchad vers Cameroun, payé, journal complet) et IFK-DEMO-0002 (Jean M., 1 500 000 XAF, Cameroun vers Tchad, en attente de dépôt), les points de collecte fictifs, les points de retrait et les opérateurs Mobile Money fictifs. Le prochain transfert créé reçoit IFK-DEMO-0003.

Avec `IFRIK_DEMO_RESET_ENABLED=true`, l'admin peut remettre la démo à zéro par `POST /api/v1/admin/demo/reset`. Tout le monde doit alors se reconnecter.

## Tests

```powershell
.\mvnw.cmd test
```

Les tests d'intégration démarrent un PostgreSQL 19 avec Testcontainers (Docker requis). Sans Docker, ou en CI avec un service PostgreSQL, ils peuvent utiliser une base existante, vidée avant chaque test :

```powershell
$env:IFRIK_TEST_DB_URL = "jdbc:postgresql://localhost:5432/ifrik_test"; $env:IFRIK_TEST_DB_USER = "ifrik"; $env:IFRIK_TEST_DB_PASSWORD = "..."; .\mvnw.cmd test
```

Ils couvrent : les frontières entre modules, les matrices complètes de transitions KYC et transfert, le calcul des frais, l'authentification (rotation et vol de jeton), le KYC, les transferts de bout en bout (scénarios S1 et S4, idempotence en concurrence, conflits de version, remboursement à prévoir, notifications sans doublon) et le profil démo (jeu de données et remise à zéro).

## Publier l'image Docker

Le workflow GitHub Actions **Publish backend image** se lance uniquement manuellement. Dans **Actions**, sélectionner ce workflow, cliquer sur **Run workflow**, choisir la branche et saisir un tag d'image (par exemple `v1.0.0`), puis lancer l'exécution. Le workflow doit être présent sur la branche par défaut pour apparaître dans Actions.

Les tests applicatifs et les tests de démo tournent séparément pour isoler leurs bases. Si les deux réussissent, l'image de la branche choisie est construite et publiée sur `ghcr.io/ifrik-africa/backend` avec le tag demandé et un tag `sha-<commit court>`. Réutiliser un tag peut remplacer l'image associée. La publication utilise le `GITHUB_TOKEN` fourni par Actions avec le droit d'écriture sur les packages ; la visibilité du package se règle dans GitHub Packages.

## Carte de l'API (`/api/v1`)

| Domaine | Endpoints | Rôle |
|---|---|---|
| Authentification | `POST /auth/register`, `/auth/login`, `/auth/refresh`, `/auth/logout` | public |
| Profil | `GET /me` | connecté |
| Référentiels | `GET /countries`, `/corridors`, `/corridors/{id}/payout-methods` | connecté |
| KYC | `GET` et `PUT /kyc/me`, `POST /kyc/me/documents`, `DELETE /kyc/me/documents/{id}`, `POST /kyc/me/submit` | client |
| Transferts | `POST /transfers/quote`, `POST` et `GET /transfers`, `GET /transfers/{id}`, `/deposit-instructions`, `GET` et `POST /deposit-proofs`, `GET /receipt`, `POST /cancel` | client |
| Fichiers | `GET /files/{id}` | propriétaire, opérateur, admin |
| Notifications | `GET /notifications`, `/notifications/unread-count`, `POST /notifications/{id}/read`, `/notifications/read-all` | connecté |
| Back-office | `GET /backoffice/dashboard`, `/backoffice/clients`, `/backoffice/kyc-files` (+ `validate`, `request-complement`, `reject`), `/backoffice/transfers` (+ `confirm-deposit`, `reject-deposit`, `start-processing`, `mark-paid`, `cancel`, `reject`, `comments`, `receipt`, `deposit-proofs`) | opérateur, admin |
| Administration | `/admin/users`, `/admin/corridors/{id}`, `/admin/collection-points`, `/admin/payout-options/{id}`, `POST /admin/demo/reset` | admin |

Règles communes :

* Toute action qui change un statut exige la `version` lue par l'appelant ; une version périmée répond 409 `VERSION_CONFLICT`.
* La création d'un transfert et l'envoi d'un justificatif acceptent l'en-tête `Idempotency-Key` : la même requête rejouée renvoie la ressource déjà créée (200), une autre requête avec la même clé est refusée (422 `IDEMPOTENCY_KEY_REUSED`).
* Un client qui demande la ressource d'un autre client reçoit 404.
* Les montants sont en francs CFA (XAF), entiers. Les frais sont toujours indicatifs.
