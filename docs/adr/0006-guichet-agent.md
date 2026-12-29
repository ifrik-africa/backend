# 0006. Guichet de l'agent : fiche client, KYC manuel et demande de transfert

**Status**: Proposed (habilitations et points ouverts à confirmer par les associés)
**Date**: 2026-12-29
**Dépend de**: [0002. Modèle de données et cycles de statuts](0002-modele-donnees-statuts.md), [0003. Identité](0003-identite-keycloak.md), [0004. Agences et UV](0004-agences-uv.md)
**Modifie**: la règle de l'ADR 0002 « `VALIDATED` reste acquis même si la CNI expire »

## Contexte

Priorité de la prochaine version : un agent doit pouvoir servir au guichet un client qui n'a pas de compte en ligne. Il crée sa fiche, vérifie son identité, saisit sa demande de transfert et l'imprime. L'équipe a aussi répondu à la question « Le KYC est-il refait à chaque envoi ? » : une seule fois, tant que la pièce est valable.

## Décision

Un module `counter` assemble les modules existants, qui gardent leurs règles. Il n'y a ni deuxième dossier KYC ni deuxième cycle de transfert.

| Besoin | Réponse |
|---|---|
| Fiche client | Un `app_user` de rôle client **sans e-mail ni compte Keycloak**. Le téléphone reste unique |
| Recherche | Par téléphone ou numéro de pièce **exact** sur tous les clients ; par nom, seulement parmi ceux de l'agence |
| KYC manuel | L'agent remplit le dossier, joint le recto et le verso de la CNI, confirme avoir vu l'original et laisse une remarque. Agence, auteur et date sont enregistrés, puis le dossier part à l'approbation. E-mail, adresse et ville sont facultatifs au guichet ; les consentements restent obligatoires |
| Demande | Même création que le client en ligne (devis, frais figés, référence unique), avec un **motif obligatoire**. Le départ est le pays de l'agence |
| Impression | PDF A4 créé à la demande, jamais stocké. Chaque impression est journalisée : la première est l'original, les suivantes portent « DUPLICATA » |

### KYC fait une seule fois

Un KYC validé vaut pour toutes les agences et tous les envois. Quand la pièce expire, les nouveaux transferts sont refusés (`KYC_EXPIRED`) et le dossier redevient modifiable, au guichet comme en ligne : il repasse en brouillon, les anciennes photos sont remplacées, et une nouvelle décision est nécessaire. Les transferts déjà créés continuent.

### Habilitations

L'admin IFRIK les donne et les retire par agence. Aucune n'est donnée par défaut.

| Habilitation | Permet | Pour qui |
|---|---|---|
| `KYC_APPROVAL` | Décider des dossiers contrôlés par ses agents, et ouvrir leurs pièces | super partenaire |
| `CASH_COLLECTION` | Confirmer l'encaissement d'un transfert | agent |

**Celui qui contrôle n'approuve pas** (décidé le 29 décembre 2026). Une agence d'agent n'a qu'un utilisateur, qui approuverait forcément son propre contrôle : elle ne peut donc pas recevoir `KYC_APPROVAL`. La décision elle-même refuse aussi l'auteur du contrôle.

Sans aucune habilitation, seuls les opérateurs et admins IFRIK décident des KYC. Les pièces ne sont ouvertes qu'au client, à IFRIK et au super partenaire `KYC_APPROVAL` concerné : l'agent qui a joint une photo ne peut pas la rouvrir.

### Validation des fonds

Les statuts de l'ADR 0002 suffisent. Leur libellé au guichet :

| Statut | Libellé | Qui fait avancer |
|---|---|---|
| `PENDING_DEPOSIT` | Demande émise, non encaissée | agent `CASH_COLLECTION`, qui saisit le montant compté |
| `DEPOSIT_CONFIRMED` | Encaissée, décaissement en attente d'autorisation | opérateur (`start-processing`) |
| `PROCESSING` | Décaissement autorisé | agent du pays d'arrivée, ou opérateur |
| `PAID` | Payée | |

Le montant reçu doit être exactement le total, frais compris ; sinon rien ne change (`RECEIVED_AMOUNT_MISMATCH`).

Un client sans compte en ligne ne peut pas lire son code de retrait dans l'application. L'agence qui a encaissé le voit donc et le lui remet. Pour un client qui a un compte, le code reste visible de lui seul.

## Options écartées

| Option | Pourquoi |
|---|---|
| Compte Keycloak créé par l'agent, avec un e-mail inventé | Des identifiants que personne ne maîtrise, et un mot de passe connu de l'agent |
| Table `customer` séparée | Deux sortes d'expéditeurs dans les transferts, le KYC et le back-office |
| Nouveaux statuts pour le guichet | Les statuts existants disent déjà la même chose ; seul le libellé change |
| PDF stocké à la création | Une copie à protéger, avec un statut vite périmé |

## Conséquences

* L'e-mail d'un client peut être vide dans les réponses de l'API : le front doit l'accepter.
* `cash-in` exige désormais `receivedXaf`. Les agents déjà créés gardent le droit d'encaisser (migration V11) ; les nouveaux doivent être habilités.
* Nouvelle dépendance : Apache PDFBox. Les lettres latines africaines sont imprimées ; un caractère absent de la police (arabe, par exemple) est remplacé par « ? ».

## Points à trancher

1. Quels super partenaires reçoivent `KYC_APPROVAL` ? Tant qu'aucun ne l'a, IFRIK approuve tout.
2. Montant reçu différent du total : refusé aujourd'hui. Faut-il gérer un versement partiel ?
3. Ouverture d'un compte en ligne par un client créé au guichet : aujourd'hui, l'inscription avec son numéro est refusée.
4. Remise du code de retrait par SMS plutôt que par l'agence.
5. Autres pièces que la CNI (passeport, carte consulaire).
6. Annulation d'une demande par l'agent : aujourd'hui, seul un opérateur le peut pour un client sans compte.
