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

Toutes sous `/api/v1`. « RH » désigne les rôles `HR` et `COMPANY_ADMIN`.

| Route | Accès |
|---|---|
| `POST auth/login`, `auth/refresh`, `auth/logout` | public |
| `POST auth/password/forgot`, `auth/password/reset` | public (`reset` sert aussi à accepter une invitation) |
| `GET, POST platform/companies`, `PUT platform/companies/{id}/status` | Super Admin |
| `GET users`, `POST users/invitations`, `POST users/{id}/invitation`, `PUT users/{id}/active` | RH |
| `PUT users/{id}/roles` | admin entreprise |
| `GET, POST employees`, `GET, PUT employees/{id}`, `PUT employees/{id}/active` | RH |
| `GET, POST departments`, `PUT, DELETE departments/{id}` | RH |
| `GET holidays` | connecté ; `POST, PUT, DELETE` : RH |
| `GET leave-types` | connecté ; `POST`, `PUT leave-types/{id}` : RH |
| `GET, POST leave-policies`, `GET, POST employees/{id}/policy-assignments` | RH |
| `GET workflows/active`, `POST workflows` | RH |
| `POST leave-balances/open`, `accrue`, `carry-over`, `adjustments` | RH |
| `GET employees/{id}/leave-balances`, `GET leave-balances/{id}/transactions` | RH |
| `GET leave-balances/me`, `GET notifications` | connecté |
| `POST leave-requests/preview`, `POST, GET leave-requests` | employé (ses demandes) |
| `GET leave-requests/{id}` | auteur, RH, validateur en cours |
| `POST leave-requests/{id}/cancel` | auteur |
| `POST attachments` (multipart `file`) | employé |
| `GET attachments/{id}`, `GET leave-requests/{id}/attachments` | auteur, rôle `HR` |
| `GET approvals`, `POST approvals/{id}/approve`, `.../reject` | validateur de l'étape, ou son délégué |
| `POST devices`, `DELETE devices` (`{"token": "..."}` Firebase) | connecté |
| `GET calendar?from=&to=` | connecté (RH : toute l'entreprise ; sinon département et équipe) |
| `GET reports/leaves.xlsx`, `.pdf` (`?from=&to=`) | RH, admin entreprise |
| `GET /actuator/health` | public |

## Règles appliquées

- Les jours sont réservés à l'envoi, débités à l'approbation finale, rendus en cas de refus ou d'annulation.
- Un congé approuvé peut être annulé tant qu'il n'a pas commencé.
- Une demande sans validateur possible est refusée à l'envoi.
- Personne ne valide sa propre demande ni ne corrige son propre solde.
- Une demande reste dans une même année civile.
- Circuits et politiques ne sont jamais modifiés : un nouvel enregistrement crée une version.
- Seul l'administrateur d'entreprise attribue les rôles `HR` et `COMPANY_ADMIN`.

### Soldes

- Chaque nuit à 02:00 : report de l'année passée, puis acquisition des mois terminés. Les routes `open`, `accrue` et `carry-over` font la même chose à la demande ; les rejouer ne crédite rien deux fois.
- Un mois est acquis si l'employé est entré au plus tard le 15.
- Le report est limité par `maxCarryOver` de la politique et calculé une seule fois : des jours libérés ensuite sur l'année passée se corrigent à la main.
- Pour demander un congé de l'année suivante avant le 1er janvier, les RH ouvrent l'année avec `open`.
- Reprise d'un existant : saisir les soldes par `adjustments` **et** faire commencer les affectations de politique à la date de reprise, sinon les mois passés sont crédités en plus.

### Sécurité

- Jeton d'accès de 15 minutes, jeton de rafraîchissement de 30 jours à usage unique ; en réutiliser un ferme la session.
- Un compte désactivé ou un rôle retiré garde son jeton d'accès jusqu'à son expiration (15 minutes au plus).
- 5 échecs de connexion par adresse et compte bloquent 15 minutes (30 par compte, 50 par adresse). Derrière un proxy inverse, configurer `server.forward-headers-strategy` pour que l'adresse du client soit la bonne.
- Liens d'invitation (3 jours) et de réinitialisation (30 minutes) à usage unique, de la forme `WEB_URL/mot-de-passe#token=...`.
- Justificatifs (PDF, PNG, JPEG, 5 Mo) : type vérifié sur le contenu, lisibles par leur auteur et les RH seulement. Les managers ne les voient pas. Ils sont stockés non chiffrés dans `UPLOAD_DIR`, à inclure dans les sauvegardes.

## E-mails et notifications push

Chaque notification est d'abord enregistrée en base, puis envoyée en arrière-plan (cinq essais). Sans configuration, rien n'est envoyé.

- **E-mail** : variables `MAIL_*` du fichier `.env`. Essai local sans vrai serveur : `docker compose --profile mail up`, puis boîte de réception sur `http://localhost:8025`.
- **Push** : déposer la clé du compte de service Firebase dans `secrets/` (ignoré par git) et renseigner `FIREBASE_CREDENTIALS_FILE=/secrets/<fichier>.json`. Jamais essayé avec un vrai projet Firebase.

Le PDF utilise la police standard : les caractères arabes ne s'affichent pas (l'Excel les gère).

## Déploiement

La CI (`.github/workflows/ci.yml`) lance les tests et construit l'image. `render.yaml` décrit la base, l'API et le client web pour Render.

1. New > Blueprint, puis choisir ce dépôt.
2. Saisir `SUPER_ADMIN_EMAIL`, `SUPER_ADMIN_PASSWORD` et les variables `MAIL_*`.
3. Vérifier que l'adresse de l'API est celle de la règle `/api/*` de `render.yaml`, sinon la corriger.
4. Essayer une connexion depuis le site web : le relais `/api/*` n'a pas encore été essayé sur Render.

**Avant un usage réel :**

- La page `/mot-de-passe` du web ne sait pas encore lire le lien reçu : une personne invitée ne peut pas choisir son mot de passe depuis le site.
- Offre gratuite : l'API s'endort sans trafic (les envois attendent son réveil), les ports SMTP sortants sont bloqués, la base expire après 30 jours et les justificatifs ne sont pas conservés.
- Sans le profil `dev`, seul le Super Admin est créé.

Les invitations et les réinitialisations passent par e-mail : renseigner `MAIL_*`, et mettre dans `WEB_URL` l'adresse publique du client web, sans barre finale (le lien ouvre sa page `/mot-de-passe`). Sans SMTP, personne ne reçoit son lien.

## Pas encore fait

Contrats, délégations par l'API, relance après `slaDays`, antivirus sur les fichiers, fuseau horaire propre à chaque entreprise (tout est calculé à Casablanca), test de charge.
