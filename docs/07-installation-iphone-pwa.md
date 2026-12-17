# 07 — Installation iPhone (PWA, sans Flutter)

Objectif : utiliser le simulateur MerchantPay depuis un iPhone, installé comme une application web (PWA), sur le même réseau local que le PC. Le paiement reste **simulé** (PSP simulé du backend).

## 1. Trouver l’IP du PC

Sur le PC, dans PowerShell :

```powershell
Get-NetIPAddress -AddressFamily IPv4 | Where-Object { $_.IPAddress -like '192.168.*' } | Select-Object IPAddress,InterfaceAlias
```

Choisissez l’IP du même réseau que l’iPhone (souvent `192.168.1.x`, `192.168.0.x` ou `192.168.137.1` si partage de connexion).

## 2. Arrêter l’ancienne instance (si une tourne déjà)

```powershell
Get-NetTCPConnection -LocalPort 8080 -State Listen | Select-Object OwningProcess
Stop-Process -Id <PID>
```

## 3. Démarrer le backend pour l’iPhone

```powershell
cd "C:\Users\Prince LAWSON\MerchantPay"
.\scripts\demarrer-iphone.ps1
```

Le script détecte automatiquement l’IP locale principale. Pour la forcer : `.\scripts\demarrer-iphone.ps1 -Ip 192.168.1.73`.

Le script :
- force l’écoute sur `0.0.0.0:8080` ;
- configure les QR codes pour pointer vers `http://IP_DU_PC:8080/#/pay/...` ;
- autorise le CORS depuis l’IP du PC ;
- crée (si possible) une règle firewall entrante TCP 8080.

Sur l’iPhone, Safari : `http://IP_DU_PC:8080`.

## 4. Installer sur l’écran d’accueil

Dans Safari : bouton **Partager** → **Sur l’écran d’accueil** → **Ajouter**.

L’application s’ouvre ensuite en plein écran comme une app.

## 5. Démonstration

- Commerçant : compte pré-rempli `demo@merchantpay.local` / `Demo@2026`.
- Client : le QR affiché contient l’IP du PC ; l’iPhone peut ouvrir directement le lien `/#/pay/<référence>`.
- Si l’iPhone arrive sur la page client uniquement, le bouton « Démonstration » ramène à la vue commerçant+client.

## Dépannage

- **Safari : « Impossible de se connecter »** → PC et iPhone ne sont pas sur le même réseau, ou firewall/antivirus bloque le port 8080.
- **Le QR pointe vers localhost** → le script n’a pas été utilisé, ou `MERCHANTPAY_PUBLIC_BASE_URL` n’est pas défini.
- **Erreur CORS dans la console** → vérifier que `MERCHANTPAY_CORS_ORIGINS` contient `http://IP_DU_PC:8080`.
- **PWA non installable** → l’installation nécessite Safari (pas Chrome) et une page servie en HTTP sur le réseau local ; l’icône et le manifeste sont livrés dans `merchantpay-simulator/`.

##Limites

- PWA = simulateur web installé, **pas une app Flutter native**.
- Le vrai flux PI-SPI n’est pas câblé : l’encaissement reste simulé (`merchantpay.psp.provider=SIMULATED`).
- Sur iOS, certaines fonctionnalités PWA (notifications, background) restent limitées ; ce POC ne les utilise pas.
