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

## Ce qui existe

| Route | Accès |
|---|---|
| `POST /api/v1/auth/login` | public |
| `GET /api/v1/employees` | RH, admin entreprise |
| `GET /api/v1/leave-balances/me` | connecté |
| `POST /api/v1/leave-requests/preview` | connecté |

Le schéma complet de la base est dans `src/main/resources/db/migration`.

## Pas encore fait

Création et validation des demandes, moteur de circuit, jeton de rafraîchissement, limitation des tentatives de connexion, mot de passe oublié.
