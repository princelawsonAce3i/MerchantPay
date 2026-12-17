# 04 — Guide de démonstration du POC (10 minutes)

**Support :** simulateur web (http://localhost:8080) branché sur le vrai backend Spring Boot.
**Message clé :** « Un QR unique, une preuve de paiement fiable, une gestion commerciale intégrée. »

## Avant la démo
1. Démarrer le backend (voir [README](../README.md)). Attendre `Started MerchantPayApplication`.
2. Ouvrir http://localhost:8080 en plein écran (≥ 1400 px de large pour voir les deux téléphones et les coulisses).
3. Phrase d'honnêteté à dire d'emblée : *« Le prestataire de paiement est simulé. L'intégration PI-SPI attend l'accès à la documentation officielle de la BCEAO. »*

## Déroulé

| Temps | Action | À dire |
|---|---|---|
| 0:00 | Téléphone commerçant → **Se connecter** (compte pré-rempli) | « Une commerçante de Lomé ouvre son application. » |
| 0:30 | Montrer l'accueil : encaissé du jour, en attente, échoués, 7 jours | « Elle voit sa journée en un coup d'œil. » |
| 1:00 | **Encaisser un paiement** → taper 7 500 → **Générer le QR** | « Trois gestes. Le backend initialise le paiement chez le PSP et génère un QR à usage unique, valable 10 minutes. » |
| 2:00 | Téléphone client → **Scanner** | « Le client voit le nom du commerçant, le montant et la référence **avant** de payer : pas de surprise, pas de fraude au QR. » |
| 3:00 | **Payer** → page du PSP → code secret → **Confirmer** | « Le code secret est saisi chez le PSP, jamais chez nous. » |
| 4:00 | Le téléphone du commerçant passe au vert | « Le statut n'est “Payé” qu'après **vérification auprès du PSP**. Une page de succès ou une capture d'écran ne prouvent rien. » |
| 5:00 | **Voir le reçu** → Télécharger / imprimer | « Reçu horodaté, référencé, imprimable en PDF. » |
| 6:00 | Coulisses → **Rejouer la notification** | « Si le PSP renvoie deux fois la même notification, on n'encaisse pas deux fois. » |
| 7:00 | Coulisses → **Notification falsifiée** | « Un fraudeur envoie un faux “paiement réussi” : signature invalide, rejet, trace dans le journal. » |
| 8:00 | Nouvel encaissement, validité 1 min, ne pas payer | « QR expiré = plus payable. » (ou cocher **Panne PSP** pour montrer un échec propre) |
| 9:00 | **Console admin** → Transactions, Notifications PSP, Journal d'audit, suspendre un marchand | « La supervision voit tout ; un marchand suspendu ne peut plus encaisser. » |
| 10:00 | Clôture | Décisions demandées (ci-dessous). |

## Variantes utiles
- **Refus du payeur** : sur la page PSP, « Simuler un refus » → écran orange côté commerçant, pas de reçu.
- **Notification perdue** : décocher « Le PSP envoie sa notification » → le commerçant est quand même confirmé, car le backend interroge le PSP.
- **API** : lien « API (Swagger) » en haut à droite pour un public technique.

## Décisions à demander à la Direction
1. Valider la poursuite du POC vers le sandbox PI-SPI réel.
2. Obtenir de la BCEAO le renouvellement du certificat du portail ou un export de la documentation.
3. Identifier l'établissement participant partenaire et le positionnement réglementaire d'ACE3I.
4. Autoriser l'installation de Flutter et Docker sur le poste de développement.

## Ce que la démo ne prouve pas encore
Aucune transaction réelle ; PSP simulé ; pas d'application mobile native ; pas de factures ni dépenses ; QR au format interne MerchantPay (le format interopérable officiel reste à intégrer).
