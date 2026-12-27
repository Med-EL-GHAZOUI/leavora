# Leavora : MCD et MLD

## MCD (entités et associations)

```mermaid
erDiagram
  ENTREPRISE ||--o{ UTILISATEUR : possede
  ENTREPRISE ||--o{ DEPARTEMENT : organise
  ENTREPRISE ||--o{ TYPE_CONGE : definit
  ENTREPRISE ||--o{ JOUR_FERIE : declare
  ENTREPRISE ||--o{ WORKFLOW : configure
  UTILISATEUR |o--o| EMPLOYE : correspond
  DEPARTEMENT ||--o{ EMPLOYE : regroupe
  EMPLOYE |o--o{ EMPLOYE : encadre
  EMPLOYE ||--|{ CONTRAT : signe
  TYPE_CONGE ||--o{ POLITIQUE : precise
  EMPLOYE ||--o{ AFFECTATION : recoit
  POLITIQUE ||--o{ AFFECTATION : concerne
  EMPLOYE ||--o{ SOLDE : detient
  TYPE_CONGE ||--o{ SOLDE : porte
  SOLDE ||--o{ MOUVEMENT : historise
  EMPLOYE ||--o{ DEMANDE : soumet
  TYPE_CONGE ||--o{ DEMANDE : classe
  POLITIQUE ||--o{ DEMANDE : regit
  DEMANDE ||--o{ JUSTIFICATIF : joint
  WORKFLOW ||--|{ ETAPE : comporte
  DEMANDE ||--o| CIRCUIT : suit
  WORKFLOW ||--o{ CIRCUIT : instancie
  CIRCUIT ||--o{ DECISION : enregistre
  EMPLOYE ||--o{ DECISION : prend
  UTILISATEUR ||--o{ NOTIFICATION : recoit
  EMPLOYE ||--o{ DELEGATION : delegue
  EMPLOYE ||--o{ DELEGATION : remplace
  UTILISATEUR ||--o{ JOURNAL_AUDIT : genere

  ENTREPRISE { string nom
    string pays
    string fuseau
    string statut }
  UTILISATEUR { string email
    string motDePasseHache
    boolean actif }
  EMPLOYE { string matricule
    string nom
    string prenom
    string poste
    date dateEmbauche }
  DEPARTEMENT { string nom
    int effectifMinimal }
  CONTRAT { string type
    date debut
    date fin }
  TYPE_CONGE { string code
    string libelle
    boolean deduitSolde
    boolean justificatifObligatoire }
  POLITIQUE { int version
    decimal joursParMois
    decimal reportMax
    string modeDecompte }
  SOLDE { int annee
    decimal acquis
    decimal reporte
    decimal ajuste
    decimal pris
    decimal enAttente }
  MOUVEMENT { string nature
    decimal jours
    string motif }
  DEMANDE { date debut
    date fin
    decimal jours
    string motif
    string statut }
  JUSTIFICATIF { string nomFichier
    string cleStockage }
  JOUR_FERIE { date date
    string libelle }
  WORKFLOW { string nom
    int version }
  ETAPE { int ordre
    string typeValidateur
    int delaiJours
    decimal joursMinimum }
  CIRCUIT { int etapeCourante
    string statut }
  DECISION { string avis
    string commentaire
    datetime dateDecision }
  NOTIFICATION { string type
    datetime lueLe }
  DELEGATION { date debut
    date fin }
  JOURNAL_AUDIT { string action
    string entite
    datetime date }
```

### Cardinalités Merise principales

| Association | Côté A | Côté B |
|---|---|---|
| soumet | Employé (0,n) | Demande (1,1) |
| classe | Type de congé (0,n) | Demande (1,1) |
| regroupe | Département (0,n) | Employé (1,1) |
| encadre | Manager (0,n) | Employé (0,1) |
| détient | Employé (0,n) | Solde (1,1) |
| suit | Demande (0,1) | Circuit (1,1) |
| comporte | Workflow (1,n) | Étape (1,1) |
| enregistre | Circuit (0,n) | Décision (1,1) |

## MLD (schéma relationnel PostgreSQL)

**Clé primaire en gras**, `#` = clé étrangère. Toutes les clés primaires sont des UUID.

- companies(**id**, name, logo_url, country, timezone, status, created_at)
- users(**id**, #company_id, email, password_hash, active, created_at)
- user_roles(**#user_id**, **role**)
- departments(**id**, #company_id, name, #head_employee_id, min_present, active)
- employees(**id**, #company_id, #user_id, #department_id, #manager_id, matricule, first_name, last_name, phone, position, hire_date, status)
- contracts(**id**, #company_id, #employee_id, type, start_date, end_date)
- leave_types(**id**, #company_id, code, name, deducts_balance, requires_attachment, active)
- leave_policies(**id**, #company_id, #leave_type_id, name, version, days_per_month, max_carry_over, counting_mode, valid_from)
- leave_policy_assignments(**id**, #company_id, #employee_id, #policy_id, date_from, date_to)
- leave_balances(**id**, #company_id, #employee_id, #leave_type_id, year, acquired, carried_over, adjusted, taken, pending, lock_version, accrued_month, carry_over_done)
- leave_balance_transactions(**id**, #company_id, #balance_id, #request_id, kind, days, reason, #created_by, created_at)
- holidays(**id**, #company_id, date, label)
- leave_requests(**id**, #company_id, #employee_id, #leave_type_id, #policy_id, start_date, end_date, start_half_day, end_half_day, days, reason, status, created_at)
- attachments(**id**, #company_id, #employee_id, #request_id, file_name, storage_key, mime_type, size_bytes, created_at)
- approval_workflows(**id**, #company_id, name, version, active)
- workflow_steps(**id**, #company_id, #workflow_id, position, approver_kind, #approver_user_id, delegable, sla_days, min_days, refusal_comment_required)
- approval_instances(**id**, #company_id, #request_id, #workflow_id, current_step, status)
- approval_actions(**id**, #company_id, #instance_id, step_position, #actor_employee_id, decision, comment, decided_at)
- delegations(**id**, #company_id, #from_employee_id, #to_employee_id, date_from, date_to)
- notifications(**id**, #company_id, #user_id, type, payload, read_at, created_at)
- audit_logs(**id**, #company_id, #actor_user_id, action, entity, entity_id, details, created_at)
- refresh_tokens(**id**, #user_id, family_id, token_hash, expires_at, revoked_at)
- password_tokens(**token_hash**, #user_id, purpose, expires_at, used_at)
- login_attempts(**key**, attempts, window_start)

Les abonnements (`subscriptions`) sont reportés à une version ultérieure.

## Contraintes d'intégrité

| Contrainte | Règle couverte |
|---|---|
| `UNIQUE (company_id, matricule)` sur employees | matricule unique par entreprise |
| `UNIQUE (email)` sur users | un utilisateur appartient à une seule entreprise (RG01) |
| Clés étrangères composites `(x_id, company_id)` | impossible de lier des données de deux entreprises (RG12) |
| `UNIQUE (employee_id, leave_type_id, year)` sur leave_balances | un seul solde par type et par année |
| `UNIQUE (request_id)` sur approval_instances | un circuit par demande |
| `UNIQUE (instance_id, step_position)` sur approval_actions | pas de double validation d'une étape (RG06) |
| `CHECK (end_date >= start_date)` | dates cohérentes |
| Contrainte d'exclusion sur un intervalle horodaté (`tsrange`), pour les demandes `EN_ATTENTE` et `APPROUVEE` d'un même employé | pas de chevauchement ; une demi-journée commence ou finit à midi |
| Verrou de ligne (`SELECT ... FOR UPDATE`) sur leave_balances | deux demandes simultanées ne dépassent pas le solde |

`company_id` est nul uniquement pour le compte Super Admin.

## Index principaux

| Index | Usage |
|---|---|
| `leave_requests (company_id, status, start_date)` | listes et tableaux de bord |
| `leave_requests (employee_id, start_date)` | historique d'un employé |
| `approval_instances (company_id, status, current_step)` | demandes à valider |
| `notifications (user_id, read_at)` | notifications non lues |

## Traçabilité des règles de gestion

| Règle | Où elle est garantie |
|---|---|
| RG01, RG12 | `company_id`, clés étrangères composites |
| RG02, RG11 | contrôle d'accès dans les services (rôle et périmètre) |
| RG03, RG04, RG05 | `LeaveRequestService`, `WorkingDayCalculator` |
| RG06 | unicité `(instance_id, step_position)` |
| RG07, RG08, RG09 | `BalanceService` et mouvements de solde |
| RG10 | `approval_actions`, `audit_logs` |
| RG13, RG14 | versions de politique et de circuit, jamais modifiées après usage |

## À confirmer avec les RH

- Valeur de `days_per_month`, majoration d'ancienneté et plafond selon le droit marocain.
- Sort des jours reportés non utilisés.
- Possibilité d'annuler un congé déjà commencé.
