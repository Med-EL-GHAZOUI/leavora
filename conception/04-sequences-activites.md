# Leavora : Séquences et activités

## Séquence : soumettre une demande

```mermaid
sequenceDiagram
  actor E as Employé
  participant App as Mobile / Web
  participant API as LeaveRequestService
  participant Cal as WorkingDayCalculator
  participant Bal as BalanceService
  participant WF as WorkflowEngine
  participant N as NotificationService

  E->>App: type, dates, motif
  App->>API: POST /api/v1/leave-requests
  API->>Cal: compter les jours
  Cal-->>API: 4 jours
  API->>API: vérifier chevauchement et justificatif
  API->>Bal: réserver 4 jours
  alt solde insuffisant
    Bal-->>API: refus
    API-->>App: 422 avec le motif
  else solde suffisant
    Bal-->>API: réservé
    API->>WF: démarrer le circuit
    WF->>N: notifier le validateur de l'étape 1
    API-->>App: 201, demande EN_ATTENTE
  end
```

La réservation, la création de la demande et le démarrage du circuit se font dans une seule transaction.

## Séquence : valider en deux étapes

```mermaid
sequenceDiagram
  actor M as Manager
  actor R as Responsable RH
  participant API as API
  participant WF as WorkflowEngine
  participant Bal as BalanceService
  participant N as NotificationService

  M->>API: POST /api/v1/approvals/{id}/approve
  API->>WF: décision étape 1
  WF->>WF: vérifier droit ou délégation
  WF->>N: notifier les RH
  alt les RH approuvent
    R->>API: POST /api/v1/approvals/{id}/approve
    API->>WF: décision étape 2
    WF->>Bal: débiter les jours réservés
    WF->>N: demande approuvée
  else les RH refusent
    R->>API: POST /api/v1/approvals/{id}/reject
    API->>WF: refus avec commentaire
    WF->>Bal: libérer les jours réservés
    WF->>N: demande refusée
  end
```

## Activité : calcul des jours décomptés

```mermaid
flowchart TD
  A([Début]) --> B[total = 0, jour = date de début]
  B --> C{Mode jours calendaires ?}
  C -- oui --> F[Compter le jour]
  C -- non --> D{Week-end ?}
  D -- oui --> G[Ignorer]
  D -- non --> E{Jour férié ?}
  E -- oui --> G
  E -- non --> F
  F --> H{Jour suivant dans la période ?}
  G --> H
  H -- oui --> C
  H -- non --> I[Retirer 0,5 par demi-journée sur un jour compté]
  I --> J([Total])
```

Exemple des maquettes : du 18 au 24 août 2027 = 7 jours, moins 2 jours de week-end et le 20 août férié, soit **4 jours**.

## Activité : moteur de validation

```mermaid
flowchart TD
  A([Demande soumise]) --> B{Reste-t-il une étape ?}
  B -- non --> Z[APPROUVEE : débiter et notifier]
  B -- oui --> C{Étape applicable selon la durée ?}
  C -- non --> B
  C -- oui --> D[Notifier le validateur ou son délégué]
  D --> E{Décision avant le délai ?}
  E -- non --> R[Relancer le validateur]
  R --> E
  E -- approuve --> B
  E -- refuse --> X[REFUSEE : libérer et notifier]
  Z --> F([Fin])
  X --> F
```

Si aucune étape n'est applicable, la configuration du circuit est refusée à l'enregistrement : une demande ne doit jamais être approuvée sans validateur.
