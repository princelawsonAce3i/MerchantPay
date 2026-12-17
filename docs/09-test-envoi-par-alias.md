# 09 — Tester l’envoi d’argent par alias (sandbox PI-SPI)

## Ce qui est vérifié

Le 17/12/2026, par appels réels au sandbox PI-SPI :

- `GET /v1/comptes` → HTTP 200, un compte de test est visible : `67045725423280775338` (type `TRAN`, statut `OUVERT`).
- `POST /v1/paiements-envoyes` → route d’envoi réelle.
  - `POST /v1/paiements` (chemin indiqué dans l’OpenAPI tiers du SDK) → HTTP 403 : cette route n’existe pas dans ce sandbox.
  - Un corps `{}` → HTTP 400.
  - Un corps complet avec alias invalides → HTTP 403 et `GET /v1/paiements-envoyes?size=5` reste à `total=0`.
- `GET /v1/comptes/{numero}/alias` → HTTP 404 : la création/liste d’alias n’est pas exposée par l’API sandbox testée.

Conclusion : **la tuyauterie d’envoi par alias est testable**, mais il faut récupérer les alias valides depuis le portail BCEAO (menu *Alias des comptes* / *Clients virtuels*). Le portail `developer.pispi.bceao.int` reste inaccessible localement (certificat expiré le 05/12/2026).

## 1. Test sans risque (dry-run)

Depuis le PC :

```powershell
cd "C:\Users\Prince LAWSON\MerchantPay"
.\scripts\tester-envoi-alias.ps1
```

Le script :
- obtient un jeton OAuth2 ;
- envoie une requête `POST /v1/paiements-envoyes` avec des alias délibérément invalides ;
- vérifie que la requête est rejetée et qu’aucun paiement n’apparaît dans `/paiements-envoyes`.

Résultat attendu :

```text
HTTP 403
Liste /paiements-envoyes : total=0
RESULTAT: OK - la requete a ete rejetee comme prevu (alias invalides).
```

Cela valide : jeton, `x-api-key`, route, format du corps, et absence de transaction réelle.

## 2. Test avec de vrais alias sandbox

Récupère d’abord deux alias valides sur le portail BCEAO :
- `payeurAlias` : alias du compte débité (ACE3i / compte de test) ;
- `payeAlias` : alias du bénéficiaire (client virtuel ou compte marchand de test).

Puis :

```powershell
.\scripts\tester-envoi-alias.ps1 `
  -PayeurAlias "<alias-payeur>" `
  -PayeAlias "<alias-beneficiaire>" `
  -Montant 100 `
  -Send
```

`Montant` est en **centimes XOF** : `100` = 1 FCFA.

Le script envoie :

```json
{
  "txId": "MP-<timestamp>",
  "montant": 100,
  "payeurAlias": "...",
  "payeAlias": "...",
  "confirmation": false,
  "motif": "Test MerchantPay PI-SPI"
}
```

Réponses possibles :
- `200` avec `statut: ENVOYE` ou `IRREVOCABLE` : paiement sandbox soumis.
- `200` avec `statut: REJETE` et `statutRaison: BE23` : alias bénéficiaire invalide.
- `400` : format de requête invalide.
- `403` : interdiction métier (alias inconnu, solde, plafond, scope manquant).

Vérifie ensuite :

```powershell
.\scripts\tester-pispi.ps1 -BaseUrl http://localhost:8080
```

et regarde si `GET /v1/paiements-envoyes?size=5` remonte la transaction.

## 3. Schéma confirmé

Champs requis :

| Champ | Type | Rôle |
|---|---|---|
| `txId` | string | Identifiant unique côté MerchantPay |
| `montant` | number | Montant en centimes XOF |
| `payeurAlias` | string | Alias du compte débité |
| `payeAlias` | string | Alias du bénéficiaire |
| `confirmation` | boolean | `false` = envoi direct ; `true` = attend `PUT /paiements/{txId}/confirmations` |

Champs optionnels : `motif`, `refDocType`, `refDocNumero`, `programme`.

Types d’alias :
- `SHID` : UUID de 36 caractères, pour tous les clients ;
- `MCOD` : code marchand, pour les clients business (C, B, G) ;
- `MBNO` : numéro mobile, pour les particuliers (P).

## 4. Limite importante

Ce test est **sandbox uniquement**. Le backend MerchantPay n’a pas encore d’adaptateur `PiSpiGateway` : le bouton « payer » de la démo utilise toujours le PSP simulé (`merchantpay.psp.provider=SIMULATED`).

Le script `tester-envoi-alias.ps1` parle directement à l’API PI-SPI ; il ne modifie pas encore le parcours d’encaissement MerchantPay.
