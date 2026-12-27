# Leavora mobile

Application Flutter des employés et des validateurs, branchée sur l'API Leavora (`../backend`).

## Lancer

1. Démarrer l'API (voir `../backend/README.md`) sur le port 8080.
2. Sur un téléphone Android en USB :

```bash
adb reverse tcp:8080 tcp:8080
flutter run
```

Autre adresse : `flutter run --dart-define=API_URL=https://mon-serveur`. Sur l'émulateur Android,
`http://10.0.2.2:8080` marche aussi. Le HTTP sans TLS n'est autorisé que dans la version debug.
La version web demande que l'API soit servie sur la même origine : elle n'a pas de CORS.

## Tests

```bash
flutter test
```

`test/live_api_test.dart` rejoue le circuit complet contre une vraie API (voir l'en-tête du fichier).

## Écrans et limites de l'API

Les 14 écrans mobiles des maquettes sont présents. Certaines informations des maquettes ne sont pas
encore fournies par l'API ; l'application ne les invente pas.

| Écran | Manque | Ce qui est affiché |
|---|---|---|
| Accueil, Profil | fiche de l'utilisateur connecté (nom, poste, manager, embauche) | nom déduit de l'e-mail, rôle, e-mail |
| Mot de passe oublié | réinitialisation | message « contactez les RH » |
| Soldes | mouvements du solde | historique reconstitué depuis les demandes et l'acquis |
| Nouvelle demande | envoi de justificatifs, détail des jours fériés | bouton informatif, total des jours exclus |
| Détail, Confirmation, Demandes | circuit, noms des validateurs, motif du refus | statut de la demande |
| Calendrier | jours fériés, absences de l'équipe | ses propres congés et les week-ends |
| Équipe | présence, seuil, chevauchements | demandes à valider |
| Notifications | lecture / non lu | liste, texte complété depuis les demandes |

Les messages d'erreur détaillés du serveur ne sont pas transmis
(`server.error.include-message` est désactivé) : l'application affiche un message selon le code HTTP.
