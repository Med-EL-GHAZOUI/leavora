import { useState, type FormEvent } from 'react'
import { Link, Navigate } from 'react-router-dom'
import { useAuth } from '../auth'
import { ErrorText } from '../ui'

export const Login = () => {
  const { user, login } = useAuth()
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  if (user) return <Navigate to="/" replace />

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    setBusy(true)
    setError('')
    try {
      await login(String(form.get('email')).trim(), String(form.get('password')))
    } catch (e) {
      setError((e as Error).message)
      setBusy(false)
    }
  }

  return (
    <main className="auth">
      <form onSubmit={submit}>
        <img src="/logo.svg" alt="Leavora" width={64} height={64} />
        <h1>Bon retour</h1>
        <p className="muted">Connectez-vous à votre espace entreprise.</p>
        <label>
          Adresse e-mail professionnelle
          <input name="email" type="email" autoComplete="username" placeholder="prenom.nom@entreprise.ma" required />
        </label>
        <label>
          Mot de passe
          <input name="password" type="password" autoComplete="current-password" maxLength={72} required />
        </label>
        <Link to="/mot-de-passe">Mot de passe oublié ?</Link>
        <ErrorText>{error}</ErrorText>
        <button className="primary" disabled={busy}>
          {busy ? 'Connexion…' : 'Se connecter'}
        </button>
        <p className="muted">Pas de compte ? Demandez une invitation à votre service RH.</p>
      </form>
    </main>
  )
}

export const ForgotPassword = () => (
  <main className="auth">
    <div>
      <img src="/logo.svg" alt="Leavora" width={64} height={64} />
      <h1>Mot de passe oublié ?</h1>
      <p className="muted">La réinitialisation par e-mail n’est pas encore disponible. Contactez votre service RH.</p>
      <Link to="/connexion">Retour à la connexion</Link>
    </div>
  </main>
)
