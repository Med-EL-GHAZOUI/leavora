# Leavora : Diagramme de classes

`companyId` est présent dans toutes les classes métier (isolation multi-tenant). Il n'est pas répété dans les diagrammes.

## Organisation

```mermaid
classDiagram
  direction LR
  class Company { +UUID id
    +String name
    +String country
    +String timezone
    +CompanyStatus status }
  class User { +UUID id
    +String email
    -String passwordHash
    +Set~Role~ roles
    +boolean active
    +authenticate() }
  class Employee { +UUID id
    +String matricule
    +String firstName
    +String lastName
    +String position
    +Date hireDate
    +seniorityYears() int }
  class Department { +UUID id
    +String name
    +int minPresent
    +boolean active }
  class Contract { +ContractType type
    +Date startDate
    +Date endDate }
  Company "1" *-- "0..*" User
  Company "1" *-- "0..*" Department
  User "1" -- "0..1" Employee
  Department "1" o-- "0..*" Employee
  Employee "0..1" --> "0..*" Employee : manage
  Department "0..*" --> "0..1" Employee : responsable
  Employee "1" *-- "1..*" Contract
```

## Politiques et soldes

```mermaid
classDiagram
  direction LR
  class LeaveType { +String code
    +String name
    +boolean deductsBalance
    +boolean requiresAttachment
    +boolean active }
  class LeavePolicy { +int version
    +Decimal daysPerMonth
    +Decimal maxCarryOver
    +CountingMode countingMode
    +Date validFrom }
  class PolicyAssignment { +Date from
    +Date to }
  class LeaveBalance { +int year
    +Decimal acquired
    +Decimal carriedOver
    +Decimal adjusted
    +Decimal taken
    +Decimal pending
    +available() Decimal
    +reserve(days)
    +release(days)
    +debit(days) }
  class BalanceTransaction { +TransactionKind kind
    +Decimal days
    +String reason
    +DateTime createdAt }
  class Holiday { +Date date
    +String label }
  class Employee
  LeaveType "1" -- "0..*" LeavePolicy
  Employee "1" -- "0..*" PolicyAssignment
  LeavePolicy "1" -- "0..*" PolicyAssignment
  Employee "1" -- "0..*" LeaveBalance
  LeaveType "1" -- "0..*" LeaveBalance
  LeaveBalance "1" *-- "0..*" BalanceTransaction
```

`available() = acquired + carriedOver + adjusted - taken - pending`

## Demandes et workflow

```mermaid
classDiagram
  direction LR
  class LeaveRequest { +Date startDate
    +Date endDate
    +boolean startHalfDay
    +boolean endHalfDay
    +Decimal days
    +String reason
    +RequestStatus status
    +submit()
    +cancel() }
  class Attachment { +String fileName
    +String storageKey
    +String mimeType }
  class ApprovalWorkflow { +String name
    +int version
    +boolean active }
  class WorkflowStep { +int position
    +ApproverKind approverKind
    +boolean delegable
    +int slaDays
    +Decimal minDays
    +boolean refusalCommentRequired
    +appliesTo(request) boolean }
  class ApprovalInstance { +int currentStep
    +InstanceStatus status
    +advance() }
  class ApprovalAction { +int stepPosition
    +Decision decision
    +String comment
    +DateTime decidedAt }
  class Employee
  class LeaveType
  class LeavePolicy
  Employee "1" -- "0..*" LeaveRequest : soumet
  LeaveType "1" -- "0..*" LeaveRequest
  LeavePolicy "1" -- "0..*" LeaveRequest : version appliquée
  LeaveRequest "1" *-- "0..*" Attachment
  LeaveRequest "1" -- "0..1" ApprovalInstance
  ApprovalWorkflow "1" *-- "1..*" WorkflowStep
  ApprovalWorkflow "1" -- "0..*" ApprovalInstance
  ApprovalInstance "1" *-- "0..*" ApprovalAction
  Employee "1" -- "0..*" ApprovalAction : décide
```

## Classes transverses

```mermaid
classDiagram
  direction LR
  class Delegation { +Date from
    +Date to
    +isActive(date) boolean }
  class Notification { +NotificationType type
    +Json payload
    +DateTime readAt
    +markAsRead() }
  class AuditLog { +String action
    +String entity
    +UUID entityId
    +Json details
    +DateTime createdAt }
  class Employee
  class User
  Employee "1" -- "0..*" Delegation : délègue
  Employee "1" -- "0..*" Delegation : remplace
  User "1" -- "0..*" Notification : reçoit
  User "1" -- "0..*" AuditLog : auteur
```

## Services métier

```mermaid
classDiagram
  direction TB
  class LeaveRequestService { +submit(command) LeaveRequest
    +cancel(requestId) }
  class WorkingDayCalculator { +count(period, policy, holidays) Decimal }
  class BalanceService { +reserve()
    +release()
    +debit()
    +credit() }
  class WorkflowEngine { +start(request) ApprovalInstance
    +decide(instanceId, decision, comment) }
  class NotificationService { +notify(user, type) }
  LeaveRequestService ..> WorkingDayCalculator
  LeaveRequestService ..> BalanceService
  LeaveRequestService ..> WorkflowEngine
  WorkflowEngine ..> BalanceService
  WorkflowEngine ..> NotificationService
```

## États d'une demande

```mermaid
stateDiagram-v2
  [*] --> BROUILLON
  BROUILLON --> EN_ATTENTE : soumettre (réserve les jours)
  EN_ATTENTE --> EN_ATTENTE : étape validée
  EN_ATTENTE --> APPROUVEE : dernière étape validée (débite)
  EN_ATTENTE --> REFUSEE : refus (libère)
  EN_ATTENTE --> ANNULEE : annulation (libère)
  APPROUVEE --> ANNULEE : annulation autorisée (recrédite)
  REFUSEE --> [*]
  ANNULEE --> [*]
```
