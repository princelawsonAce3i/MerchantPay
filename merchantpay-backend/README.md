# merchantpay-backend

Backend principal : seul responsable des opérations métier et des paiements.

## Pile
Java 21 · Spring Boot 3.5.16 · Spring Security (JWT HS256) · Spring Data JPA · Flyway · PostgreSQL / H2 · springdoc-openapi · ZXing (QR).

## Lancer

```powershell
& "$env:USERPROFILE\.tools\apache-maven-3.9.9\bin\mvn.cmd" spring-boot:run
```

- Simulateur : http://localhost:8080
- Swagger : http://localhost:8080/swagger-ui.html
- Profil par défaut `dev` : base H2 fichier (`./data/`), PSP simulé, comptes de démo créés au démarrage.

Avec PostgreSQL : `--spring.profiles.active=dev,postgres` et les variables `MERCHANTPAY_DB_URL`, `MERCHANTPAY_DB_USER`, `MERCHANTPAY_DB_PASSWORD`.

## Tests

```powershell
& "$env:USERPROFILE\.tools\apache-maven-3.9.9\bin\mvn.cmd" test
```

21 tests : signature HMAC (5), machine à états (5), parcours HTTP de bout en bout (11) — succès, idempotence, notification falsifiée, échec, notification perdue, expiration, annulation, isolation entre marchands, suspension, contrôles d'accès, panne PSP.

## Variables d'environnement

| Variable | Rôle | Obligatoire hors dev |
|---|---|---|
| `MERCHANTPAY_JWT_SECRET` | Clé de signature JWT (≥ 32 octets) | oui |
| `MERCHANTPAY_PSP_WEBHOOK_SECRET` | Clé HMAC des notifications du PSP simulé | oui (mode simulé) |
| `MERCHANTPAY_ADMIN_EMAIL` / `MERCHANTPAY_ADMIN_PASSWORD` | Compte admin initial | non |
| `MERCHANTPAY_DB_URL` / `_USER` / `_PASSWORD` | PostgreSQL | oui |
| `MERCHANTPAY_PUBLIC_BASE_URL` | URL publique encodée dans les QR (IP du PC pour iPhone/PWA) | oui |
| `MERCHANTPAY_CORS_ORIGINS` | Origines autorisées, séparées par des virgules | oui si accès réseau |
| `SERVER_ADDRESS` / `SERVER_PORT` | Interface et port d'écoute (`0.0.0.0:8080` pour iPhone) | non |
| `PISPI_TOKEN_URL` / `PISPI_API_BASE_URL` / `PISPI_CLIENT_ID` / `PISPI_CLIENT_SECRET` / `PISPI_API_KEY` | Contrôle de connexion au sandbox PI-SPI (lecture seule) | non |

## Organisation du code

```
com.ace3i.merchantpay
├── auth          inscription, connexion, JWT
├── merchant      marchands, statut actif/suspendu
├── payment       demandes, transactions, webhooks, réconciliation, expiration
├── psp           port PspGateway + HMAC ; psp/sim = PSP simulé
├── qrcode        génération PNG et historique des QR
├── notification  notifications marchand
├── dashboard     indicateurs
├── admin         supervision
├── audit         journal des opérations sensibles
└── config        sécurité, OpenAPI, données de démo
```

## Note Windows
Si le chemin de `%TEMP%` contient un espace, le JDK ne peut pas ouvrir ses canaux internes
(« Unable to establish loopback connection »). Le `pom.xml` active automatiquement sous Windows
`-Djdk.net.unixdomain.tmpdir=C:/Users/Public` pour `spring-boot:run` et les tests. Pour un `java -jar`, ajoutez cette option.
