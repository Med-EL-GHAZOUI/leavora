# Leavora API

Spring Boot 3.5, Java 17, PostgreSQL 17, Flyway.

## Tests

```bash
mvn test
```

Les tests démarrent un vrai PostgreSQL embarqué : Docker n'est pas nécessaire.

## Lancer avec Docker

À la racine du dépôt, copier `.env.example` vers `.env`, renseigner les trois valeurs vides, puis :

```bash
docker compose up --build
```

L'API écoute sur `http://localhost:8080` (autre port : `API_PORT`). Avec le profil `dev`, Swagger est sur `/swagger-ui.html` et les comptes fictifs `salma@demo.test` (RH), `karim@demo.test` (manager) et `yasmine@demo.test` (employée) utilisent le mot de passe `LEAVORA_DEMO_PASSWORD`.

## Routes

| Route | Accès |
|---|---|
| `POST /api/v1/auth/login` | public |
| `GET /api/v1/employees` | RH, admin entreprise |
| `GET /api/v1/leave-types`, `GET /api/v1/leave-balances/me` | connecté |
| `POST /api/v1/leave-requests/preview` | connecté |
| `POST /api/v1/leave-requests`, `GET /api/v1/leave-requests` | employé (ses demandes) |
| `GET /api/v1/leave-requests/{id}` | auteur, RH, validateur en cours |
| `POST /api/v1/leave-requests/{id}/cancel` | auteur |
| `GET /api/v1/approvals`, `POST /api/v1/approvals/{id}/approve`, `.../reject` | validateur de l'étape, ou son délégué |
| `GET /api/v1/notifications` | connecté |
| `POST /api/v1/devices`, `DELETE /api/v1/devices` (`{"token": "..."}` Firebase) | connecté |
| `GET /api/v1/calendar?from=&to=` | connecté (RH : toute l'entreprise ; sinon département et équipe) |
| `GET /api/v1/reports/leaves.xlsx`, `.pdf` (`?from=&to=`) | RH, admin entreprise |
| `GET /actuator/health` | public |

## Règles appliquées

- Les jours sont réservés à l'envoi, débités à l'approbation finale, rendus en cas de refus ou d'annulation.
- Un congé approuvé peut être annulé tant qu'il n'a pas commencé.
- Une demande sans validateur possible est refusée à l'envoi.
- Personne ne valide sa propre demande.
- Une demande reste dans une même année civile.

Le schéma complet de la base est dans `src/main/resources/db/migration`.

## E-mails et notifications push

Chaque notification est d'abord enregistrée en base, puis envoyée en arrière-plan (cinq essais). Sans configuration, rien n'est envoyé.

- **E-mail** : variables `MAIL_*` du fichier `.env`. Essai local sans vrai serveur : `docker compose --profile mail up`, puis boîte de réception sur `http://localhost:8025`.
- **Push** : déposer la clé du compte de service Firebase dans `secrets/` (ignoré par git) et renseigner `FIREBASE_CREDENTIALS_FILE=/secrets/<fichier>.json`. Jamais essayé avec un vrai projet Firebase.

Le PDF utilise la police standard : les caractères arabes ne s'affichent pas (l'Excel les gère).

## Déploiement

La CI (`.github/workflows/ci.yml`) lance les tests et construit l'image. `render.yaml` décrit l'API et sa base pour Render (New > Blueprint). Limites de l'offre gratuite : l'API s'endort sans trafic (les envois attendent son réveil), les ports SMTP sortants sont bloqués et la base expire après 30 jours. Sans le profil `dev`, aucun compte n'est créé.

## Pas encore fait

Configuration des circuits, politiques et employés par l'API, envoi de justificatifs (les types qui en exigent un sont refusés), acquisition et report automatiques des soldes, jeton de rafraîchissement, limitation des tentatives de connexion, mot de passe oublié, test de charge des demandes simultanées.
