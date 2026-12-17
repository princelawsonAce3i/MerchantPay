# 08 — Tester la connexion PI-SPI (sandbox)

## État testé

Le 17/12/2026, depuis `C:\Users\Prince LAWSON\MerchantPay`, la connexion au sandbox PI-SPI a été vérifiée avec succès :
- `configured: true`
- `tokenObtained: true`
- jeton OAuth2 obtenu : `expires_in = 86400 s`, 22 scopes
- 5 lectures GET en HTTP 200 :
  - `/webhooks`
  - `/demandes-paiements?size=5`
  - `/paiements-recus?size=5`
  - `/paiements-envoyes?size=5`
  - `/comptes/transactions?size=5`

Cela prouve seulement l’**authentification et la lecture** dans le sandbox. Aucun paiement réel n’est encore créé : le fournisseur de paiement actif reste `SIMULATED`.

## 1. Lancer l’application avec PI-SPI

Les secrets PI-SPI sont chargés depuis `infrastructure/.env` (jamais versionné). Le script masque les valeurs à l’écran.

```powershell
cd "C:\Users\Prince LAWSON\MerchantPay"
.\scripts\demarrer-pispi.ps1 -Ip 192.168.1.73 -StopExisting
```

Sans `-Ip`, le script détecte automatiquement l’IP locale principale.  
`-StopExisting` arrête l’instance déjà présente sur le port 8080.

Le script définit :
- `PISPI_TOKEN_URL`
- `PISPI_API_BASE_URL`
- `PISPI_CLIENT_ID`
- `PISPI_CLIENT_SECRET`
- `PISPI_API_KEY` (alias lu depuis `CLE` si besoin)
- `SERVER_ADDRESS=0.0.0.0` pour l’accès iPhone/PWA

## 2. Test rapide en ligne de commande

Depuis le PC :

```powershell
.\scripts\tester-pispi.ps1 -BaseUrl http://localhost:8080
```

Depuis un autre appareil du réseau (ou pour tester l’accès IP) :

```powershell
.\scripts\tester-pispi.ps1 -BaseUrl http://192.168.1.73:8080
```

Résultat attendu :

```text
configured    : True
tokenObtained : True
...
RESULTAT: PI-SPI OK (token + lectures)
```

Le script ne affiche ni jeton, ni client secret, ni api key.

## 3. Test depuis l’interface web / iPhone

1. Ouvrir `http://localhost:8080` sur le PC ou `http://192.168.1.73:8080` sur l’iPhone.
2. Cliquer sur **Console admin**.
3. Se connecter :
   - `admin@merchantpay.local`
   - `Admin@Demo2026`
4. Onglet **Connexion PI-SPI**.
5. Cliquer sur **Tester la connexion**.

L’écran doit afficher :
- `Connecté` / `jeton obtenu`
- la durée d’expiration du jeton et le nombre de scopes
- le tableau des 5 endpoints avec `HTTP 200`

## 4. Interprétation

| Résultat | Signification |
|---|---|
| `configured: false` | une variable `PISPI_*` manque dans l’environnement du processus |
| `tokenObtained: false` + HTTP 400/401 | credentials invalides ou token URL incorrecte |
| serveur de jetons injoignable | réseau/DNS/TLS bloqué |
| `configured: true`, `tokenObtained: true`, probes HTTP 403 | `x-api-key` absent/invalide (`PISPI_API_KEY` / `CLE`) |
| probes HTTP 200 | lecture PI-SPI OK |

## 5. Limite importante

Ce test ne valide **pas** :
- la création d’une demande de paiement (`POST /v1/demandes-paiements`)
- la création de webhook (`POST /v1/webhooks`)
- la signature des notifications
- le remboursement / annulation
- le parcours d’encaissement réel via PI-SPI

Ces opérations nécessitent l’adaptateur `PspGateway` PI-SPI, qui n’est pas encore implémenté. Le parcours d’encaissement de la démo reste donc avec le PSP simulé.
