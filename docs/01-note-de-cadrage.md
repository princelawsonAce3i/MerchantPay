# 01 — Note de cadrage fonctionnel

**Projet :** MerchantPay — plateforme d'encaissement marchand par QR Code, facturation et gestion commerciale
**Cible :** commerçants, restaurants, boutiques, pharmacies, PME et prestataires au Togo
**Nature :** Proof of Concept présentable à la Direction

---

## 1. Problème adressé

Au Togo, les petits commerçants encaissent majoritairement en espèces ou via des solutions de mobile money propriétaires (ex. Mixx by Yas, T-Money). Conséquences :
- un commerçant doit afficher plusieurs QR / numéros selon l'opérateur du client ;
- aucun suivi consolidé des ventes, dépenses et factures ;
- preuves de paiement fragiles (captures d'écran, SMS faciles à falsifier).

L'interopérabilité instantanée portée par la BCEAO (PI-SPI) permet d'imaginer **un seul point d'encaissement** acceptant les clients de tout établissement participant.

## 2. Proposition de valeur

1. **Un QR unique** pour encaisser, quel que soit l'établissement du client (via le PSP).
2. **Une preuve de paiement fiable** : seul le PSP fait foi, jamais une page de succès ou une capture.
3. **Une gestion commerciale intégrée** : factures, dépenses, fournisseurs, tableau de bord.
4. **Une simplicité d'usage** pensée pour des commerçants peu à l'aise avec le numérique.

## 3. Objectifs du POC

| # | Objectif | Indicateur de réussite |
|---|---|---|
| O1 | Démontrer un parcours d'encaissement QR complet de bout en bout | Paiement confirmé et reçu disponible en < 2 min de démo |
| O2 | Prouver la robustesse du traitement des paiements | Échecs, expirations, timeouts, notifications en double et signatures invalides gérés et visibles |
| O3 | Isoler l'intégration PSP | Passage du PSP simulé au sandbox réel sans modifier le métier |
| O4 | Donner de la visibilité au commerçant | Tableau de bord : encaissé, en attente, échoué |
| O5 | Préparer l'industrialisation | Architecture, modèle de données, sécurité documentés |

## 4. Acteurs

| Acteur | Rôle |
|---|---|
| **Commerçant (MERCHANT_OWNER)** | Crée des demandes de paiement, consulte ventes, reçus, tableau de bord |
| **Caissier (MERCHANT_CASHIER)** — *phase 2* | Encaisse sur un point de vente, sans accès aux rapports |
| **Client payeur** | Scanne le QR, vérifie le commerçant et le montant, paie dans le parcours sécurisé du PSP |
| **Administrateur (ADMIN)** | Supervise marchands, transactions, journaux et incidents |
| **PSP / PI-SPI** (système externe) | Initialise, exécute et notifie les paiements |
| **Module Analytics** (système interne, Python) | Produit statistiques et rapports, en lecture seule |

## 5. Besoins fonctionnels (priorisés MoSCoW pour le POC)

| ID | Besoin | Priorité POC |
|---|---|---|
| BF-01 | Inscription d'un commerçant et de son activité | Must |
| BF-02 | Connexion sécurisée (JWT) et rôles | Must |
| BF-03 | Profil marchand : catégorie, téléphone, statut actif/suspendu | Must |
| BF-04 | Demande de paiement avec montant, libellé, référence et expiration | Must |
| BF-05 | Génération d'un QR dynamique pour la demande | Must |
| BF-06 | Page de vérification client (commerçant + montant + validité) | Must |
| BF-07 | Initialisation de la transaction auprès du PSP via adaptateur | Must |
| BF-08 | Réception et vérification des notifications PSP | Must |
| BF-09 | Contrôle du statut auprès du PSP avant confirmation | Must |
| BF-10 | Historique des transactions et reçu | Must |
| BF-11 | Notifications au commerçant | Must |
| BF-12 | Tableau de bord des encaissements | Must |
| BF-13 | Supervision administrateur (marchands, transactions, journaux) | Should |
| BF-14 | QR statique marchand (montant saisi par le client) | Should — dépend du PSP |
| BF-15 | Factures, lignes, PDF, QR de paiement | Could (phase 2) |
| BF-16 | Fournisseurs, dépenses, échéances | Could (phase 2) |
| BF-17 | Paiement fournisseurs, remboursements | Won't (POC) — dépend du PSP |

## 6. Besoins non fonctionnels

- **Sécurité** : JWT court, mots de passe BCrypt, rôles, secrets en variables d'environnement, HTTPS hors local, signature des notifications vérifiée, journal d'audit.
- **Fiabilité** : idempotence des créations (`Idempotency-Key`) et des notifications (identifiant d'événement unique), machine à états stricte.
- **Traçabilité** : chaque changement de statut journalisé avec horodatage et origine.
- **Performance** : création de demande < 1 s hors latence PSP.
- **Ergonomie** : 3 actions max pour encaisser, gros boutons, libellés en français simple, montants en FCFA sans décimale.
- **Portabilité** : configuration DEV / SANDBOX / PROD par profils.
- **Données** : aucune donnée de carte ou d'authentification client stockée.

## 7. Règles de gestion

| ID | Règle |
|---|---|
| RG-01 | Montant entier en FCFA (XOF), strictement positif, plafonné à 5 000 000 FCFA par demande dans le POC. |
| RG-02 | Seul un marchand **ACTIF** peut créer une demande de paiement. |
| RG-03 | Une demande a une durée de validité (par défaut 10 min). Au-delà : statut `EXPIRED`, plus aucun paiement accepté. |
| RG-04 | Statuts d'une demande : `CREATED → PENDING → SUCCEEDED / FAILED / EXPIRED / CANCELLED`. Un statut final ne change plus. |
| RG-05 | Une demande n'est `SUCCEEDED` qu'après **notification signée valide ET confirmation du statut par l'API du PSP**. |
| RG-06 | Une notification déjà traitée (même identifiant d'événement) est ignorée sans effet de bord. |
| RG-07 | Une notification à signature invalide ou trop ancienne est rejetée et journalisée comme incident. |
| RG-08 | Deux créations avec la même `Idempotency-Key` pour le même marchand renvoient la même demande. |
| RG-09 | Le montant confirmé par le PSP doit être égal au montant demandé ; sinon la demande passe en anomalie. |
| RG-10 | Un reçu n'est disponible que pour une demande `SUCCEEDED`. |
| RG-11 | Le commerçant ne voit que ses propres données ; l'administrateur voit tout. |
| RG-12 | Si le PSP est injoignable à l'initialisation, la demande passe `FAILED` (« PSP indisponible ») et le commerçant peut réessayer. Si une notification se perd après initialisation, le backend réconcilie en consultant le statut auprès du PSP (à chaque consultation et par le job d'expiration). |

## 8. Cas d'utilisation principaux

```mermaid
flowchart LR
  M((Commerçant)) --> UC1[S'inscrire / se connecter]
  M --> UC2[Créer une demande de paiement]
  M --> UC3[Afficher le QR dynamique]
  M --> UC4[Consulter transactions et reçus]
  M --> UC5[Consulter le tableau de bord]
  C((Client)) --> UC6[Scanner et vérifier]
  C --> UC7[Payer via le PSP]
  P((PSP)) --> UC8[Notifier le résultat]
  A((Admin)) --> UC9[Superviser marchands et transactions]
  A --> UC10[Consulter journaux et incidents]
```

## 9. Parcours utilisateur cible (encaissement)

1. Le commerçant ouvre l'app, tape **« Encaisser »**, saisit 7 500 FCFA et un libellé facultatif.
2. Le QR s'affiche en grand avec le montant, le compte à rebours et le statut « En attente ».
3. Le client scanne : il voit **nom du commerçant, montant, référence, validité**.
4. Le client confirme et est redirigé vers le parcours sécurisé du PSP.
5. Le PSP notifie le backend ; le backend vérifie la signature puis interroge le PSP.
6. L'écran du commerçant passe au vert : **« Paiement reçu — 7 500 FCFA »**, avec le reçu.

## 10. Critères d'acceptation du POC

| ID | Critère (Given / When / Then) |
|---|---|
| CA-01 | Étant donné un marchand actif connecté, quand il crée une demande de 7 500 FCFA, alors une référence unique, un QR et une date d'expiration sont retournés. |
| CA-02 | Étant donné une demande en attente, quand le PSP notifie un succès signé et confirmé, alors la demande passe `SUCCEEDED`, une transaction est créée et le marchand est notifié. |
| CA-03 | Étant donné une notification déjà traitée, quand elle est reçue à nouveau, alors aucune transaction supplémentaire n'est créée. |
| CA-04 | Étant donné une notification à signature invalide, quand elle est reçue, alors elle est rejetée (401) et journalisée. |
| CA-05 | Étant donné une demande expirée, quand le client tente de payer, alors le paiement est refusé. |
| CA-06 | Étant donné un échec côté PSP, alors la demande passe `FAILED` et aucun reçu n'est disponible. |
| CA-07 | Étant donné deux requêtes avec la même `Idempotency-Key`, alors une seule demande existe. |
| CA-08 | Étant donné un marchand A, quand il consulte une demande du marchand B, alors l'accès est refusé (404). |
| CA-09 | Étant donné un marchand suspendu, quand il crée une demande, alors elle est refusée. |
