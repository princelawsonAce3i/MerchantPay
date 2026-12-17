# 00 — Audit de l'environnement

**Projet :** MerchantPay — POC de paiement marchand par QR Code
**Date de l'audit :** 17/12/2026
**Statut :** constat initial, avant tout développement backend / mobile

---

## 1. Dossier de travail

Le dossier du projet était **vide** au démarrage : aucun code, aucune configuration, aucun fichier à préserver.
Aucun fichier existant n'a été modifié ni supprimé.

## 2. Outils installés sur le poste

| Outil | Statut | Version / emplacement | Usage MerchantPay |
|---|---|---|---|
| Java (Temurin) | ✅ Présent | OpenJDK 21.0.12 LTS | Backend Spring Boot 3.x |
| Maven | ⚠️ Hors PATH | `~/.tools/apache-maven-3.9.9` | Build backend (ou Maven Wrapper `mvnw`, recommandé) |
| Gradle | ❌ Absent | — | Non nécessaire (Maven retenu) |
| PostgreSQL | ✅ Présent | Serveur 17 (`C:\Program Files\PostgreSQL\17`) + binaires 16 dans `~/.tools/pgsql16` ; `psql` hors PATH | Base de données |
| Docker / Docker Compose | ❌ Absent | — | **Bloquant** pour l'environnement Docker Compose demandé |
| Flutter / Dart | ❌ Absent | — | **Bloquant** pour l'application mobile |
| Android SDK / adb | ❌ Absent | — | **Bloquant** pour tester sur Android |
| Python | ✅ Présent | 3.14.7 | Module `merchantpay-analytics` |
| Node.js | ✅ Présent | 24.21 | Outillage du simulateur (facultatif) |
| Git | ✅ Présent | 2.55 | Gestion de versions (le dossier n'est pas encore un dépôt Git) |
| VS Code | ✅ Présent | — | IDE |

> Note : le développement iOS nécessite un Mac (Xcode). Sur ce poste Windows, seule la cible Android est testable.

## 3. Documentation et travaux antérieurs trouvés sur le poste

Lecture seule, aucun fichier modifié.

| Emplacement | Contenu | Intérêt pour MerchantPay |
|---|---|---|
| `~/PI-SPI Connect/` | Fiche d'opportunité, rapports d'ateliers 1 et 2 sur l'intégration PI-SPI (BCEAO) | Contexte réglementaire, exigences de sécurité (JWT, HTTPS, **mTLS**), QR marchand et Request to Pay identifiés comme **extensions futures** dans ce précédent cadrage |
| `~/POC PI-SPI/` | Prototype HTML « ePaiement Entreprise » + guide de démo + plan d'action | Précédent de démonstration à la Direction ; contient aussi un fichier `.env.local` (**non lu**, susceptible de contenir des secrets) |

## 4. Fournisseur PSP / Sandbox identifié

La capture d'écran fournie montre le **portail développeur PI-SPI de la BCEAO** (`developer.pispi.bceao.int`) :
- Business **ACE3i Africa**, `businessId` visible, 4 collaborateurs dont le porteur du projet.
- Menus disponibles : *Documentation, Cas d'usage, API référence, Playground, SDKs*, *Participant et comptes, Clients virtuels, Credentials, Alias des comptes, Transactions*.

Sources publiques confirmant le contexte :
- Communiqué BCEAO du 13/11/2025 : déploiement du **sandbox public de l'API Business PI-SPI**, documentation sur `developer.pispi.bceao.int`.
- Liste des API Business homologuées, actualisée au 01/12/2026 (bceao.int).

### ⛔ Blocage constaté

Le 17/12/2026, le portail **ne se charge pas** ni dans le navigateur intégré ni dans Chrome : erreur `ERR_CERT_DATE_INVALID`.
Contrôle du certificat présenté par `developer.pispi.bceao.int` : émis par *Amazon RSA 2048 M01*, **valide du 06/11/2025 au 05/12/2026** — il a donc **expiré** (l'horloge du poste est correcte). Seule la BCEAO peut le renouveler ; désactiver la vérification TLS n'est pas une option acceptable pour une plateforme de paiement.

**Conséquence :** la documentation exacte de l'API (endpoints, format des messages, authentification, signature des notifications, QR, Request to Pay) **n'a pas pu être lue**. Conformément aux règles du projet, **aucun endpoint PI-SPI n'est supposé** : l'intégration est isolée derrière un adaptateur, et le simulateur utilise un **PSP simulé** explicitement identifié comme tel.

## 5. Synthèse des contraintes techniques

1. **Docker et Flutter à installer** avant les étapes backend conteneurisé et mobile.
2. **Documentation PI-SPI inaccessible** → intégration réelle bloquée jusqu'à résolution du certificat (ou export PDF / Swagger de la doc par l'équipe).
3. Les **credentials sandbox** doivent rester hors du code ; on les placera dans des variables d'environnement non versionnées.
4. Le précédent cadrage PI-SPI Connect mentionne **mTLS** : à confirmer dans la doc, car cela impacte l'architecture (keystore côté backend).
