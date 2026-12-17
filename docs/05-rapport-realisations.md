# 05 — Rapport des réalisations et limites (au 17/12/2026)

## Réalisé et vérifié

| Élément | Vérification |
|---|---|
| Audit et cadrage (docs 00 à 03) | Relecture |
| Backend Spring Boot : auth JWT, marchands, demandes de paiement, QR, PSP simulé, webhooks HMAC, idempotence, réconciliation, expiration, reçus, notifications, tableau de bord, admin, audit | `mvn test` : **21 tests, 0 échec** (5 HMAC, 5 machine à états, 11 parcours HTTP de bout en bout) |
| Migration Flyway V1 (13 tables, contraintes d'unicité et de contrôle) | Appliquée sur H2 en mode PostgreSQL au démarrage et dans les tests |
| Swagger / OpenAPI | Servi sur `/swagger-ui.html` |
| Simulateur web réactif (commerçant, client, PSP, coulisses, console admin) | Parcours joué dans le navigateur : connexion → 7 500 FCFA → QR → scan → vérification → paiement PSP → « Payé » → reçu ; rejeu de notification (doublon ignoré) ; notification falsifiée (HTTP 401) ; console admin. Aucune erreur JavaScript. |

### Correspondance avec les critères d'acceptation
CA-01 à CA-09 sont couverts par `PaymentFlowIntegrationTest` (succès, doublon, signature invalide, expiration, échec, idempotence, isolation entre marchands, marchand suspendu), plus la notification perdue et la panne PSP.

## Limites connues

| Limite | Conséquence | Suite |
|---|---|---|
| **PI-SPI non intégré** : certificat du portail développeur expiré le 05/12/2026 | Aucune transaction réelle ; adaptateur PI-SPI volontairement non écrit (profil `sandbox` refuse de démarrer) | Renouvellement par la BCEAO ou export de la doc, puis credentials en variables d'environnement |
| Schéma testé sur H2 (mode PostgreSQL), pas encore sur PostgreSQL 17 | Écarts de dialecte possibles | Lancer avec le profil `postgres` (identifiants à fournir) |
| Docker et Flutter absents | Compose non testé ; pas d'app mobile | Installation des outils |
| QR au format interne (URL MerchantPay) | Non interopérable | Format QR officiel PI-SPI |
| Reçu en PDF via l'impression du navigateur | Pas de PDF généré côté serveur | US-17 |
| Pas de refresh token, pas de limitation de débit sur `/auth/login` | Sécurité à durcir avant pilote | Phase 2 |
| Commission à 0 FCFA | Indicateur « commissions » non significatif | Tarification à décider (I-07) |
| Sessions PSP simulées en mémoire | Perdues au redémarrage (les demandes expirent proprement) | Sans objet avec le vrai PSP |
| Factures, dépenses, fournisseurs, analytics | Non commencés | Sprints S3 |

## Constat technique notable
Sur ce poste, le chemin `%TEMP%` contient un espace : le JDK ne pouvait pas ouvrir ses canaux internes (Tomcat et clients HTTP en échec). Contournement intégré au `pom.xml` sous Windows (`-Djdk.net.unixdomain.tmpdir=C:/Users/Public`).
