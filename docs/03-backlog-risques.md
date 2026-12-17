# 03 — Backlog du POC, risques et informations manquantes

## 1. Backlog initial

| Sprint | ID | User story | Statut |
|---|---|---|---|
| S0 | T-01 | Audit et cadrage | ✅ Fait |
| S0 | T-02 | Structure des projets et documentation | ✅ Fait |
| S1 | US-01 | En tant que commerçant, je m'inscris avec mon activité | ✅ Backend + simulateur, testé |
| S1 | US-02 | En tant qu'utilisateur, je me connecte de façon sécurisée | ✅ Backend + simulateur, testé |
| S1 | US-03 | En tant que commerçant, je consulte mon profil marchand | ✅ Backend + simulateur, testé |
| S1 | US-04 | En tant que commerçant, je crée une demande de paiement | ✅ Backend + simulateur, testé |
| S1 | US-05 | En tant que commerçant, j'affiche un QR dynamique avec compte à rebours | ✅ Backend + simulateur, testé |
| S1 | US-06 | En tant que client, je vérifie commerçant et montant après scan | ✅ Backend + simulateur, testé |
| S1 | US-07 | En tant que système, je traite les notifications PSP de façon sûre | ✅ Avec PSP simulé, testé |
| S1 | US-08 | En tant que commerçant, je vois mes transactions et un reçu | ✅ Backend + simulateur, testé |
| S1 | US-09 | En tant que commerçant, je consulte mon tableau de bord | ✅ Backend + simulateur, testé |
| S1 | US-10 | En tant qu'admin, je supervise marchands et journaux | ✅ API + console admin du simulateur |
| S2 | US-11 | Adaptateur PI-SPI sandbox | ⛔ Bloqué (doc inaccessible) |
| S2 | US-12 | App Flutter : connexion, encaissement, historique | ⛔ Flutter à installer |
| S2 | US-13 | Docker Compose (backend + PostgreSQL) | ⛔ Docker à installer |
| S3 | US-14 | Factures, lignes, PDF, QR de facture | À faire |
| S3 | US-15 | Fournisseurs, dépenses, échéances | À faire |
| S3 | US-16 | Analytics Python (rapports par période) | À faire |
| S3 | US-17 | Reçu PDF téléchargeable | À faire |
| S4 | US-18 | Console d'administration web | À faire |

## 2. Risques

| ID | Risque | Prob. | Impact | Mitigation |
|---|---|---|---|---|
| R-01 | La doc PI-SPI reste inaccessible (certificat expiré le 05/12/2026) | Moyenne | Élevé | Demander un export PDF/OpenAPI à l'équipe ou à piz@bceao.int ; travailler sur le PSP simulé derrière le port |
| R-02 | Le QR marchand / Request to Pay n'est pas exposé par l'API Business sandbox | Moyenne | Élevé | Vérifier les « Cas d'usage » du portail ; plan B : QR MerchantPay renvoyant vers un paiement par alias |
| R-03 | Authentification mTLS / certificats exigés | Élevée | Moyen | Keystore côté backend uniquement, essai technique dédié |
| R-04 | Statut réglementaire : ACE3I n'est pas participant direct | Élevée | Élevé | Positionnement « orchestrateur technique » adossé à un participant (banque / EME) — à valider juridiquement |
| R-05 | Notifications falsifiées ou rejouées | Moyenne | Critique | HMAC, fenêtre de fraîcheur, idempotence, re-confirmation PSP (implémenté) |
| R-06 | Double encaissement | Faible | Élevé | Contraintes d'unicité, états finaux immuables (implémenté) |
| R-07 | Commerçants peu à l'aise avec le numérique | Élevée | Moyen | Parcours en 3 actions, tests utilisateurs terrain |
| R-08 | Connectivité instable | Élevée | Moyen | Polling + réconciliation par statut PSP, messages clairs |
| R-09 | Outils absents (Docker, Flutter) | Certaine | Moyen | Installation à planifier ; simulateur web en attendant |
| R-10 | Données personnelles (alias, téléphone) | Moyenne | Élevé | Minimisation, conformité loi togolaise sur les données personnelles |

## 3. Informations manquantes

| # | Information | Auprès de |
|---|---|---|
| I-01 | Accès à la documentation PI-SPI (certificat expiré) ou export PDF / fichier OpenAPI | Équipe / BCEAO |
| I-02 | Méthode d'authentification API sandbox (OAuth2 client credentials ? mTLS ? clé API ?) | Doc PI-SPI |
| I-03 | Endpoints disponibles : paiement par alias, Request to Pay, QR marchand, consultation de statut, annulation, remboursement | Doc PI-SPI |
| I-04 | Format officiel du QR interopérable (EMVCo ? spécifique BCEAO ?) | Doc PI-SPI |
| I-05 | Mécanisme de notification (webhook ? signature ? IP sources ?) | Doc PI-SPI |
| I-06 | Credentials sandbox (à fournir via variables d'environnement, jamais dans le chat ni le code) | Porteur du projet |
| I-07 | Commissions / tarification à afficher | Direction |
| I-08 | Établissement participant partenaire envisagé | Direction |
| I-09 | Charte graphique : logo MerchantPay ou ACE3I ? | Direction |

## 4. Prochaines actions recommandées

1. Résoudre l'accès au portail PI-SPI (ou obtenir un export de la documentation).
2. Installer Docker Desktop et le SDK Flutter + Android Studio.
3. Valider le simulateur et le backend (démo interne).
4. Écrire l'adaptateur PI-SPI sandbox dès lecture de la doc.
5. Démarrer l'application Flutter sur la base des API déjà testées.
