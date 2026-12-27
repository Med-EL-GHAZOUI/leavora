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

L'API écoute sur `http://localhost:8080`. Avec le profil `dev`, Swagger est sur `/swagger-ui.html` et les comptes fictifs `salma@demo.test` (RH), `karim@demo.test` (manager) et `yasmine@demo.test` (employée) utilisent le mot de passe `LEAVORA_DEMO_PASSWORD`.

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

## Règles appliquées

- Les jours sont réservés à l'envoi, débités à l'approbation finale, rendus en cas de refus ou d'annulation.
- Un congé approuvé peut être annulé tant qu'il n'a pas commencé.
- Une demande sans validateur possible est refusée à l'envoi.
- Personne ne valide sa propre demande.
- Une demande reste dans une même année civile.

Le schéma complet de la base est dans `src/main/resources/db/migration`.

## Pas encore fait

Configuration des circuits, politiques et employés par l'API, envoi de justificatifs (les types qui en exigent un sont refusés), acquisition et report automatiques des soldes, envoi d'e-mails et de notifications push, jeton de rafraîchissement, limitation des tentatives de connexion, mot de passe oublié, test de charge des demandes simultanées.
