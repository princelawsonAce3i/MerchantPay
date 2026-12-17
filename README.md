# MerchantPay — POC

Plateforme d'encaissement marchand par QR Code, de facturation et de gestion commerciale pour les commerçants au Togo.

> **État :** POC en cours. Le parcours d'encaissement fonctionne de bout en bout avec un **PSP simulé**.
> L'intégration réelle PI-SPI (BCEAO) est bloquée : le certificat TLS du portail développeur a expiré le 05/12/2026
> (voir [docs/00-audit-environnement.md](docs/00-audit-environnement.md)).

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
