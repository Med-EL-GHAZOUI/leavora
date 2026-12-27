# Leavora : Diagramme de cas d'utilisation

Mermaid n'a pas de notation « use case » native : les acteurs sont les rectangles, les cas d'utilisation sont les formes arrondies, les modules sont les cadres. Manager et Responsable RH héritent de l'Employé.

## Vue Employé, Manager, RH

```mermaid
flowchart LR
  E["👤 Employé"]
  M["👤 Manager"]
  R["👤 Responsable RH"]
  M -. hérite .-> E
  R -. hérite .-> E

  subgraph COMPTE["Compte"]
    U1([S'authentifier])
    U2([Réinitialiser le mot de passe])
    U3([Gérer son profil])
  end
  subgraph CONGE["Mes congés"]
    U4([Consulter ses soldes])
    U5([Créer une demande])
    U6([Joindre un justificatif])
    U7([Annuler une demande])
    U8([Consulter historique et calendrier])
    U9([Recevoir des notifications])
  end
  subgraph VALID["Validation"]
    V1([Approuver ou refuser une demande])
    V2([Consulter le calendrier d'équipe])
    V3([Détecter les chevauchements])
    V4([Déléguer la validation])
  end
  subgraph RH["Administration RH"]
    H1([Gérer les employés et contrats])
    H2([Configurer types et politiques])
    H3([Ajuster les soldes])
    H4([Gérer les jours fériés])
    H5([Générer et exporter les rapports])
  end

  E --- U1 & U3 & U4 & U5 & U7 & U8 & U9
  U2 -. extend .-> U1
  U6 -. extend .-> U5
  M --- V1 & V2 & V4
  V1 -. include .-> V3
  R --- V1 & H1 & H2 & H3 & H4 & H5
```

## Vue Administration

```mermaid
flowchart LR
  A["👤 Admin entreprise"]
  S["👤 Super Admin"]
  subgraph ENT["Entreprise"]
    A1([Configurer l'entreprise])
    A2([Inviter des utilisateurs])
    A3([Attribuer les rôles])
    A4([Gérer les départements])
    A5([Configurer le circuit de validation])
    A6([Consulter le journal d'audit])
  end
  subgraph PLAT["Plateforme SaaS"]
    P1([Créer une entreprise])
    P2([Activer ou suspendre une entreprise])
    P3([Consulter les statistiques globales])
  end
  A --- A1 & A2 & A3 & A4 & A5 & A6
  S --- P1 & P2 & P3
```

Tous les cas d'utilisation, sauf la réinitialisation du mot de passe, exigent d'être authentifié. Le Super Admin n'a pas accès aux données RH des entreprises.

## Correspondance avec les maquettes

| Cas d'utilisation | Écrans |
|---|---|
| S'authentifier, réinitialiser le mot de passe | 02, 03 |
| Consulter ses soldes | 04, 05 |
| Créer une demande, joindre un justificatif | 06, 07 |
| Historique, détail, annulation | 08, 09 |
| Notifications | 10 |
| Calendrier | 11 |
| Approuver, refuser, chevauchements | 12, 13 |
| Profil | 14 |
| Tableau de bord RH | 15 |
| Configurer le circuit de validation | 16 |

## Cas principal : « Créer une demande de congé »

| Élément | Description |
|---|---|
| Acteur | Employé |
| Préconditions | Authentifié, compte actif, politique de congé affectée |
| Scénario nominal | 1. Choisir le type et les dates. 2. Le système calcule les jours décomptés (week-ends et fériés exclus). 3. Le système vérifie le solde disponible et l'absence de chevauchement. 4. L'employé envoie. 5. Le système réserve les jours et notifie le premier validateur. |
| Alternatives | Solde insuffisant : envoi refusé. Chevauchement avec une de ses demandes : envoi refusé. Justificatif obligatoire absent : envoi refusé. |
| Postconditions | Demande `EN_ATTENTE`, jours réservés, action journalisée |
