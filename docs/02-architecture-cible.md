# 02 — Architecture cible

## 1. Principes

1. **Le backend Java est l'unique source de vérité** pour les paiements. Le mobile, le simulateur et l'analytics ne parlent jamais directement au PSP.
2. **Adaptateur PSP indépendant du fournisseur** (architecture hexagonale) : le métier dépend d'une interface `PspGateway`, pas de PI-SPI.
3. **Confiance zéro dans les entrées externes** : toute notification est vérifiée (signature, fraîcheur, idempotence) puis **re-confirmée par appel au PSP**.
4. **Monolithe modulaire** pour le POC : un seul déployable, des paquets par domaine, découpable plus tard.

## 2. Vue des composants

```mermaid
flowchart TB
  subgraph Clients
    MOB[App Flutter<br/>merchantpay-mobile]
    SIM[Simulateur web HTML/JS<br/>merchantpay-simulator]
    ADM[Console admin<br/>phase 2]
  end
  subgraph Backend[merchantpay-backend — Spring Boot 3 / Java 21]
    API[API REST /api/v1<br/>Spring Security + JWT]
    AUTH[auth]
    MER[merchant]
    PAY[payment<br/>machine à états]
    QR[qrcode]
    NOTIF[notification]
    AUD[audit]
    DASH[dashboard]
    PORT{{PspGateway<br/>port}}
    SIMPSP[SimulatedPspGateway<br/>profil dev]
    PISPI[PiSpiGateway<br/>profil sandbox — à implémenter<br/>après lecture de la doc]
    WH[Webhook /api/v1/webhooks/psp<br/>HMAC + idempotence]
  end
  DB[(PostgreSQL<br/>Flyway)]
  PSP[[PSP / PI-SPI Sandbox]]
  PY[merchantpay-analytics<br/>Python, lecture seule]

  MOB --> API
  SIM --> API
  ADM --> API
  API --> AUTH & MER & PAY & DASH
  PAY --> QR & NOTIF & AUD & PORT
  PORT --> SIMPSP
  PORT -.-> PISPI -.-> PSP
  PSP -.notifications.-> WH --> PAY
  SIMPSP -.notifications simulées.-> WH
  AUTH & MER & PAY & NOTIF & AUD --> DB
  PY -->|réplique / vue lecture| DB
```

## 3. Séquence — encaissement par QR dynamique

```mermaid
sequenceDiagram
  autonumber
  actor M as Commerçant
  participant B as Backend
  participant P as PSP (adaptateur)
  participant DB as PostgreSQL
  actor C as Client
  M->>B: POST /payment-requests {amount} + Idempotency-Key
  B->>DB: INSERT payment_request (CREATED)
  B->>P: initiate(reference, amount, expiresAt)
  P-->>B: pspReference, paymentUrl
  B->>DB: UPDATE status=PENDING, psp_reference
  B-->>M: reference, qrPayload, qr (PNG), expiresAt
  C->>B: GET /public/pay/{reference} (scan)
  B-->>C: marchand, montant, validité
  C->>P: paiement dans le parcours sécurisé du PSP
  P->>B: POST /webhooks/psp (signé HMAC)
  B->>B: vérifie signature + horodatage + eventId unique
  B->>P: getStatus(pspReference)
  P-->>B: SUCCEEDED, montant
  B->>DB: status=SUCCEEDED, INSERT transaction, notification, audit
  M->>B: GET /payment-requests/{id} (polling)
  B-->>M: SUCCEEDED → reçu disponible
```

**Cas alternatifs :** signature invalide → 401 + audit `WEBHOOK_REJECTED` ; événement déjà vu → 200 sans effet ; statut PSP ≠ notification → on garde le statut PSP ; montant différent → anomalie ; échéance dépassée → job d'expiration (`EXPIRED`) après dernière consultation PSP.

## 4. Machine à états d'une demande de paiement

```mermaid
stateDiagram-v2
  [*] --> CREATED
  CREATED --> PENDING: PSP initialisé
  CREATED --> FAILED: refus PSP
  PENDING --> SUCCEEDED: notification valide + statut PSP confirmé
  PENDING --> FAILED: échec confirmé
  PENDING --> EXPIRED: échéance dépassée
  PENDING --> CANCELLED: annulation marchand
  SUCCEEDED --> [*]
  FAILED --> [*]
  EXPIRED --> [*]
  CANCELLED --> [*]
```

## 5. Modèle de données (POC, migration Flyway V1)

```mermaid
erDiagram
  users ||--o{ user_roles : a
  roles ||--o{ user_roles : attribue
  users ||--o| merchants : possede
  merchants ||--o{ merchant_points_of_sale : exploite
  merchants ||--o{ merchant_qr_codes : genere
  merchants ||--o{ payment_requests : emet
  payment_providers ||--o{ payment_requests : traite
  payment_requests ||--o| transactions : aboutit
  payment_requests ||--o{ psp_webhook_events : recoit
  merchants ||--o{ notifications : recoit
  users ||--o{ audit_logs : declenche
```

| Table | Rôle | Points clés |
|---|---|---|
| `users`, `roles`, `user_roles` | Comptes et rôles | e-mail unique, hash BCrypt, statut |
| `merchants` | Activité commerciale | code marchand unique, catégorie, statut ACTIVE/SUSPENDED |
| `merchant_points_of_sale` | Points de vente | rattachés au marchand |
| `merchant_qr_codes` | QR statiques et dynamiques | type, payload, expiration, historique |
| `payment_providers` | PSP configurés | code unique (`SIMULATED`, `PISPI`) |
| `payment_requests` | Demandes de paiement | référence interne unique, référence PSP unique, `UNIQUE(merchant_id, idempotency_key)`, montant > 0, statut contrôlé |
| `transactions` | Paiements confirmés | une seule par demande (`UNIQUE(payment_request_id)`) |
| `psp_webhook_events` | Notifications reçues | `UNIQUE(provider_id, event_id)` → idempotence, résultat de la vérification |
| `notifications` | Messages au marchand | lu / non lu |
| `audit_logs` | Journal des opérations sensibles | acteur, action, entité, détails, IP, date |

Phase 2 (migrations V2+) : `customers`, `invoices`, `invoice_items`, `suppliers`, `expenses`, `merchant_accounts`.

Montants : `BIGINT` en unités XOF (le franc CFA n'a pas de subdivision) — pas de flottants.

## 6. Contrats API (v1)

| Méthode | Chemin | Accès | Description |
|---|---|---|---|
| POST | `/api/v1/auth/register` | public | Inscription commerçant + marchand |
| POST | `/api/v1/auth/login` | public | Jeton JWT |
| GET | `/api/v1/merchants/me` | MERCHANT | Profil marchand |
| POST | `/api/v1/payment-requests` | MERCHANT | Créer une demande (en-tête `Idempotency-Key`) |
| GET | `/api/v1/payment-requests` | MERCHANT | Historique |
| GET | `/api/v1/payment-requests/{id}` | MERCHANT | Détail + statut (réconciliation PSP si en attente) |
| GET | `/api/v1/payment-requests/{id}/qr` | MERCHANT | Image PNG du QR |
| POST | `/api/v1/payment-requests/{id}/cancel` | MERCHANT | Annuler une demande en attente |
| GET | `/api/v1/payment-requests/{id}/receipt` | MERCHANT | Reçu (si `SUCCEEDED`) |
| GET | `/api/v1/public/pay/{reference}` | public | Vérification client après scan |
| POST | `/api/v1/webhooks/psp` | PSP (signé) | Notification de résultat |
| GET | `/api/v1/dashboard/summary` | MERCHANT | Indicateurs |
| GET | `/api/v1/notifications` | MERCHANT | Notifications |
| GET | `/api/v1/admin/merchants` | ADMIN | Liste des marchands |
| POST | `/api/v1/admin/merchants/{id}/status` | ADMIN | Activer / suspendre |
| GET | `/api/v1/admin/payment-requests` | ADMIN | Supervision |
| GET | `/api/v1/admin/audit-logs` | ADMIN | Journaux |

Erreurs au format **RFC 9457 Problem Details**. Documentation interactive : `/swagger-ui.html`.

## 7. Stratégie d'intégration PSP

1. **Port** `PspGateway` : `initiate()`, `getStatus()`, `cancel()`, `verifyNotification()` — en vocabulaire MerchantPay.
2. **Adaptateur simulé** (profil `dev`) : reproduit un parcours réaliste (succès, échec, expiration, latence, notification en double, signature invalide) pour la démo et les tests.
3. **Adaptateur PI-SPI** (profil `sandbox`) : **ne sera écrit qu'après lecture de la documentation officielle** (endpoints, OAuth2/mTLS, format des QR, Request to Pay, signature des notifications). Aucune hypothèse n'est codée d'ici là.
4. Tests de contrat sur le port, rejoués sur chaque adaptateur.

## 8. Stratégie de sécurité

| Menace | Mesure |
|---|---|
| Vol de session | JWT signé HS256 (clé ≥ 256 bits en variable d'environnement), durée 30 min ; refresh token en phase 2 |
| Mot de passe faible / fuite | BCrypt, règles de complexité, jamais journalisé |
| Accès aux données d'un autre marchand | Filtrage systématique par `merchant_id` issu du jeton, 404 en cas d'accès croisé |
| Fausse notification de paiement | HMAC-SHA256 sur le corps brut + horodatage ≤ 5 min + `eventId` unique + **re-confirmation PSP** |
| Double paiement / double création | `Idempotency-Key`, contraintes d'unicité, états finaux immuables |
| Fuite de secrets | `.env` non versionné, aucun secret dans le mobile ni le simulateur ; coffre (Vault/KMS) en production |
| Injection / entrées invalides | Bean Validation, JPA paramétré, en-têtes de sécurité |
| Transport | HTTPS obligatoire hors local ; mTLS vers le PSP si exigé |
| Non-répudiation | `audit_logs` pour connexion, création, changement de statut, rejet de webhook, actions admin |

## 9. Environnements

| Profil | Base | PSP | Usage |
|---|---|---|---|
| `dev` | H2 en mode PostgreSQL (fichier local) ou PostgreSQL | Simulé | Démo sans installation |
| `postgres` | PostgreSQL local | Simulé | Validation du schéma réel |
| `sandbox` | PostgreSQL | PI-SPI sandbox | Après accès à la doc |
| `prod` | PostgreSQL managé | PSP production | Après validation humaine et réglementaire |
