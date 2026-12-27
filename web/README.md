# Leavora Web

React 19, TypeScript, Vite.

```bash
npm install
npm run dev
```

L'application s'ouvre sur `http://localhost:5173` et relaie `/api` vers `http://localhost:8080` (variable `API_URL` pour changer). Démarrer d'abord l'[API](../backend/README.md) avec le profil `dev` pour avoir les comptes de démonstration.

La page Paramètres repose sur les routes d'administration de l'API : sans elles, elle affiche des erreurs. Pas encore disponibles : justificatifs, calendrier d'équipe, renouvellement de session.

La page `/mot-de-passe` sert à demander un lien de réinitialisation et, avec `#token=...` (liens d'invitation et de réinitialisation), à choisir son mot de passe. Les liens pointent vers la variable `WEB_URL` de l'API : en local, la mettre à `http://localhost:5173`. Sans serveur SMTP et avec le profil `dev`, ils sont écrits dans les journaux de l'API.

En production, servir `dist/` derrière le même domaine que l'API (l'API n'autorise pas les appels d'une autre origine).
