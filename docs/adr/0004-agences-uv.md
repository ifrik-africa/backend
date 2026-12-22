# 0004. Super partenaires, agents, portefeuille client et UV

**Status**: Proposed (règles métier et tarifs à confirmer par les associés)
**Date**: 2026-12-22
**Dépend de**: [0002. Modèle de données et cycles de statuts](0002-modele-donnees-statuts.md), [0003. Identité](0003-identite-keycloak.md)

## Contexte

IFRIK veut un réseau de monnaie électronique sur le modèle de MTN MoMo et d'Orange Money au Cameroun. IFRIK vend de la monnaie électronique (les UV, unités de valeur) à des super partenaires, contre de l'argent réel. Chaque super partenaire gère entièrement ses agents, qui servent les clients.

## Décision

**IFRIK → super partenaire → agent → client.** 1 UV = 1 XAF. Trois modules :

* `ledger` : comptes, écritures et barème (frais, taxes, commissions) ;
* `agency` : super partenaires et agents ;
* `wallet` : portefeuille du client, marchands.

### Qui fait quoi

| Acteur | Peut faire |
|---|---|
| Admin IFRIK | créer et suspendre un super partenaire, créer un marchand, changer le barème |
| Opérateur IFRIK | vendre des UV aux super partenaires, voir tout le réseau (agents en lecture seule), suspendre un portefeuille, réinitialiser un code PIN |
| Super partenaire | créer, suspendre et approvisionner **ses** agents, décider de leurs demandes ; il ne sert pas de client |
| Agent | demander des UV à son super partenaire, faire les dépôts et retraits des clients |
| Client | déposer, retirer, envoyer, payer un marchand ou un transfert IFRIK |

L'agent d'un autre super partenaire répond 404. Suspendre un super partenaire bloque aussi ses agents ; les soldes sont conservés. Un agent est dans le même pays que son super partenaire.

### Grand livre

* Une écriture débite un compte et en crédite un autre dans la même transaction : **la somme des soldes vaut toujours 0**. Elle n'est jamais modifiée.
* Comptes : UV et commissions de chaque agence, portefeuille de chaque client, et trois comptes d'IFRIK (émetteur, frais, taxe). Seuls l'émetteur et les frais peuvent être négatifs.
* Montant, frais, taxe et commissions d'une opération sont des écritures séparées, liées par un même identifiant.
* Les mouvements d'argent exigent `Idempotency-Key` : un double clic ne débite qu'une fois. Exceptions : les demandes d'UV, les retraits et le règlement d'un transfert, protégés par leur statut et leur version.

### Barème

Par pays et par opération : montants minimum et maximum, frais (taux, minimum, maximum), taxe (taux et part fixe), commission de l'agent et du super partenaire. L'admin le change sans redéploiement. **Les valeurs livrées sont fictives**, proches de tarifs camerounais publiés dont les sources se contredisent.

| Opération | Limites (XAF) | Frais | Taxe (Cameroun) | Commission agent / super partenaire |
|---|---|---|---|---|
| Dépôt | 100 à 1 000 000 | 0 | 0 | 0,30 % / 0,10 % |
| Retrait | 100 à 500 000 | 1,5 %, de 50 à 4 000 | 0,2 % + 4 | 0,50 % / 0,15 % |
| Envoi entre clients | 100 à 1 000 000 | 0 | 0,2 % + 4 | — |
| Paiement marchand | 100 à 1 000 000 | 0 | 0 | — |
| Transfert IFRIK, dépôt au guichet | jusqu'à 60 000 000 | ceux du transfert | 0 | 0,30 % / 0,10 % |
| Transfert IFRIK, retrait au guichet | jusqu'à 60 000 000 | 0 | 0 | 0,50 % / 0,15 % |

Les commissions sont créditées à chaque opération sur un compte séparé, que l'agence convertit en UV. Elles sont payées par le compte de frais d'IFRIK. Les frais d'un transfert IFRIK, eux, arrivent sur le compte émetteur : ils ne viennent pas encore compenser ces commissions dans le compte de frais.

### Portefeuille

* Ouvert par le client après validation de son KYC, avec un code PIN à 5 chiffres, haché. Trois erreurs le bloquent ; IFRIK le réinitialise.
* **Dépôt** : l'agent reçoit les espèces et crédite le client.
* **Retrait** : l'agent le propose, le client le confirme avec son PIN dans les 5 minutes, puis l'agent remet les espèces. Le PIN n'est jamais donné à l'agent.
* **Envoi et paiement** : un devis montre d'abord le nom du destinataire et le coût. Une facture se paie par code marchand avec sa référence.
* Un portefeuille est national. Entre le Tchad et le Cameroun, le client passe par un transfert IFRIK, qu'il peut régler depuis son portefeuille.
* Plafonds réglables : 2 500 000 XAF par jour, 10 000 000 par mois, solde maximum 10 000 000. Les encaissements d'un marchand ne sont pas limités par le solde maximum.

### Transfert IFRIK au guichet

L'agent du pays de départ encaisse montant et frais ; celui du pays d'arrivée paie contre un code à 8 chiffres, bloqué après cinq erreurs. L'opérateur garde l'étape de contrôle entre les deux.

## Construire ou réutiliser

| Besoin | Choix | Pourquoi |
|---|---|---|
| Identité | **Réutiliser** Keycloak | ADR 0003 |
| Grand livre UV | **Construire** | Il change dans la même transaction que le transfert ou le retrait. Apache Fineract, Formance ou TigerBeetle ajoutent un service à synchroniser. À réévaluer si les volumes ou la comptabilité l'exigent |
| SMS, USSD, crédit téléphonique, factures | **Réutiliser** un agrégateur | Contrats avec des opérateurs et fournisseurs |
| Stockage S3, antivirus | **Réutiliser** SDK S3, ClamAV | PRD-02, PRD-03 |

## Hors périmètre

Menu USSD et SMS, crédit téléphonique, factures d'un fournisseur réel (Eneo, Camwater, TV), épargne et crédit, paiement en masse, envoi à une personne sans portefeuille, annulation d'une opération faite par erreur.

## Points à trancher (associés)

1. **Agrément** : en zone CEMAC, émettre de la monnaie électronique pour le public demande un établissement agréé ou une banque partenaire. À régler avant toute mise en service réelle (PO-23).
2. Taux réels des frais, taxes et commissions (PO-18), plafonds (PO-19, PO-24).
3. Pièces et contrat des super partenaires et des agents (PO-20).
4. Retrait immédiat d'un transfert, sans opérateur (PO-21).
5. Annulation d'un dépôt ou d'un envoi fait par erreur (PO-22).
6. Remboursement d'un transfert annulé qui a été payé depuis un portefeuille : aujourd'hui, il est fait hors système (PO-25).
