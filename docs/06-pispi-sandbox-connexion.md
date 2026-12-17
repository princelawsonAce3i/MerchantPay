# 06 — Connexion réelle au sandbox PI-SPI (17/12/2026)

Statut : **connexion établie** avec les identifiants ACE3i Africa (secrets dans `infrastructure/.env`, jamais affichés ni versionnés).
Uniquement des appels en **lecture**. Aucune transaction, aucun webhook créé.

## Faits vérifiés par appel réel

| Élément | Valeur constatée |
|---|---|
| Serveur de jetons | Amazon Cognito : `https://piz-simulateur-business-sandbox.auth.eu-west-1.amazoncognito.com/oauth2/token` |
| Flux | OAuth2 `client_credentials`, Client ID + Secret en Basic auth → **HTTP 200** |
| Jeton | `Bearer`, durée **86 400 s (24 h)**, 22 scopes accordés, tous préfixés `piz/` (ex. `piz/demande_paiement.write`, `piz/paiement.read`, `piz/webhook.write`) |
| URL de l'API (sans mTLS) | `https://no-mtls.piz.simulateurs.pi-bceao.com` + préfixe **`/v1`** |
| En-têtes requis | `Authorization: Bearer <jeton>` **et** `x-api-key: <clé>` (sans la clé : 403 `Forbidden`) |
| Format d'erreur | RFC 7807 (`type`, `title`, `status`, `invalid-params`) |
| Pagination | le paramètre `page` n'est pas un numéro (0 et 1 refusés) : probablement une clé de reprise ; sans lui, la 1re page est renvoyée |

| Appel | Résultat |
|---|---|
| `GET /v1/webhooks` | 200 `{"data":[],"meta":{"total":0}}` |
| `GET /v1/demandes-paiements?size=2` | 200, liste vide |
| `GET /v1/comptes/transactions?size=2` | 200, liste vide |
| `GET /v1/paiements-envoyes?size=2` | 200, liste vide |
| `GET /v1/paiements-recus?size=2` | 200, liste vide |
| `GET /v1/paiements` | 403 de la passerelle (route inexistante sous ce nom) |

## Écarts avec les sources tierces
- Le fichier OpenAPI du SDK `lomiafrica/pi-spi-sdk` indique `https://sandbox.api.pi-bceao.com/piz/v1` et un `tokenUrl` fictif : **faux pour ce sandbox**.
- Les paiements sont exposés en `paiements-envoyes` / `paiements-recus`, pas en `/paiements` (conforme au guide de C. Adjalala, pas au fichier OpenAPI).
- Le préfixe `piz/` des scopes est confirmé.

## Reste à établir avant d'écrire l'adaptateur `PiSpiGateway`
1. Le schéma exact du corps de `POST /v1/demandes-paiements` (catégories, champs obligatoires) : documentation du portail, page « API référence ».
2. Le compte et l'alias marchand de test (payé) dans le sandbox, et un payeur de test.
3. La création d'un webhook (`POST /v1/webhooks`) exige une URL publique HTTPS : il faut un tunnel ou un serveur de recette.
4. La signature des notifications : en-tête `X-Signature` en HMAC-SHA256 du corps selon les sources tierces ; à vérifier sur une vraie notification.

## Hygiène des secrets
`infrastructure/.env` contient aussi un jeton d'accès copié depuis le portail (inutile, le backend en obtient un lui-même) et des lignes au format libre. Format cible :
```
PISPI_TOKEN_URL=https://…/oauth2/token
PISPI_API_BASE_URL=https://no-mtls.piz.simulateurs.pi-bceao.com/v1
PISPI_CLIENT_ID=…
PISPI_CLIENT_SECRET=…
PISPI_API_KEY=…
```
