# MerchantPay — POC

Plateforme d'encaissement marchand par QR Code, de facturation et de gestion commerciale pour les commerçants au Togo.

> **État :** POC en cours. Le parcours d'encaissement fonctionne de bout en bout avec un **PSP simulé**.
> Le sandbox PI-SPI (BCEAO) est accessible en **lecture seule** : le backend obtient un jeton OAuth2 et expose un contrôle de connexion (`GET /api/v1/admin/pispi/status`). Test pratique : [docs/08-test-connexion-pispi.md](docs/08-test-connexion-pispi.md). Envoi par alias : [docs/09-test-envoi-par-alias.md](docs/09-test-envoi-par-alias.md). L'intégration des paiements PI-SPI (écritures/webhooks) n'est pas encore implémentée ; voir [docs/06-pispi-sandbox-connexion.md](docs/06-pispi-sandbox-connexion.md).

## iPhone / PWA

Pour tester sur iPhone sans Flutter, voir [docs/07-installation-iphone-pwa.md](docs/07-installation-iphone-pwa.md) et le script `scripts/demarrer-iphone.ps1`.

## Structure

| Dossier | Contenu | État |
|---|---|---|
| [docs/](docs/) | Audit, cadrage, architecture, backlog, guide de démo, rapport | ✅ |
| [merchantpay-backend/](merchantpay-backend/) | Java 21 / Spring Boot 3.5 / Flyway / JWT / Swagger | ✅ 21 tests au vert |
| [merchantpay-simulator/](merchantpay-simulator/) | Simulateur web HTML/JS branché sur l'API | ✅ testé dans le navigateur |
| [merchantpay-mobile/](merchantpay-mobile/) | Application Flutter | ⏳ Flutter non installé |
| [merchantpay-analytics/](merchantpay-analytics/) | Analyses Python (lecture seule) | ⏳ à venir |
| [infrastructure/](infrastructure/) | Docker Compose (PostgreSQL + backend) | ⚠️ préparé, non testé (Docker absent) |

## Démarrage rapide (Windows, PowerShell)

```powershell
cd merchantpay-backend
& "$env:USERPROFILE\.tools\apache-maven-3.9.9\bin\mvn.cmd" spring-boot:run
```

Puis ouvrir http://localhost:8080 (simulateur) et http://localhost:8080/swagger-ui.html (API).

Comptes de démonstration (profil `dev` uniquement, valeurs de test sans valeur réelle) :
- commerçant : `demo@merchantpay.local` / `Demo@2026`
- administrateur : `admin@merchantpay.local` / `Admin@Demo2026`

Guide complet : [docs/04-guide-demonstration.md](docs/04-guide-demonstration.md).
