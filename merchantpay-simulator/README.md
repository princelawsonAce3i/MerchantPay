# merchantpay-simulator

Simulateur web du POC, sans dépendance ni étape de build (HTML, CSS, JavaScript natif).
Il est servi par le backend en profil `dev` : http://localhost:8080.

## Vues
- **Démonstration** : téléphone du commerçant, téléphone du client, et panneau « Coulisses du backend »
  qui raconte en direct chaque appel API, chaque notification PSP et chaque contrôle de sécurité.
- **Console admin** : indicateurs globaux, transactions, marchands (suspendre / réactiver), notifications PSP, journal d'audit.
- **Accès direct client** : `#/pay/<référence>` (ce qu'ouvre le QR) et `#/psp/<référence PSP>`.

## Architecture
`js/app.js` : un store unique (`state`) et `update()` qui planifie un rendu ; écrans = fonctions qui renvoient du HTML ;
actions par délégation d'événements (`data-action`). Toutes les chaînes venant du serveur sont échappées.

Le jeton JWT est gardé en `sessionStorage` (fermé avec l'onglet). L'application Flutter utilisera un stockage sécurisé.
