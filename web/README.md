# Leavora Web

React 19, TypeScript, Vite.

```bash
npm install
npm run dev
```

L'application s'ouvre sur `http://localhost:5173` et relaie `/api` vers `http://localhost:8080` (variable `API_URL` pour changer). Démarrer d'abord l'[API](../backend/README.md) avec le profil `dev` pour avoir les comptes de démonstration.

Fictif ou en lecture seule tant que l'API ne les fournit pas : absences par département et configuration du circuit. Pas encore disponibles : mot de passe oublié, justificatifs, calendrier d'équipe.

En production, servir `dist/` derrière le même domaine que l'API (l'API n'autorise pas les appels d'une autre origine).
