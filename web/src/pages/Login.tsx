import { useState, type FormEvent } from 'react'
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom'
import { api } from '../api'
import { useAuth } from '../auth'
import { ErrorText } from '../ui'

const AuthPhoto = () => (
  <aside>
    <img src="/images/connexion.jpg" alt="Une équipe réunie autour d’une table" />
    <p>
      <strong>Les congés de toute l’équipe, au même endroit.</strong>
      <span>Demandes, validations et soldes en quelques clics.</span>
    </p>
  </aside>
)

export const Login = () => {
  const { user, login } = useAuth()
  const passwordChosen = Boolean(useLocation().state?.passwordChosen)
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
      <AuthPhoto />
      <form onSubmit={submit}>
        <img src="/logo.svg" alt="Leavora" width={64} height={64} />
        <h1>Bon retour</h1>
        <p className="muted">Connectez-vous à votre espace entreprise.</p>
        {passwordChosen && (
          <p className="success" role="status">
            Mot de passe enregistré. Connectez-vous.
          </p>
        )}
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

/** Les liens d'invitation et de réinitialisation arrivent sous la forme /mot-de-passe#token=... */
export const ForgotPassword = () => {
  const token = new URLSearchParams(useLocation().hash.slice(1)).get('token')

  return (
    <main className="auth">
      <AuthPhoto />
      {token ? <ResetForm key={token} token={token} /> : <ForgotForm />}
    </main>
  )
}

const ForgotForm = () => {
  const [sent, setSent] = useState(false)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    setBusy(true)
    setError('')
    try {
      await api.forgotPassword(String(form.get('email')).trim())
      setSent(true)
    } catch (e) {
      setError((e as Error).message)
      setBusy(false)
    }
  }

  return (
    <form onSubmit={submit}>
      <img src="/logo.svg" alt="Leavora" width={64} height={64} />
      <h1>Mot de passe oublié ?</h1>
      {sent ? (
        <p className="success" role="status">
          Si un compte actif correspond à cette adresse, un lien valable 30 minutes vient d’être envoyé.
        </p>
      ) : (
        <>
          <p className="muted">Indiquez votre adresse pour recevoir un lien de réinitialisation.</p>
          <label>
            Adresse e-mail professionnelle
            <input name="email" type="email" autoComplete="username" placeholder="prenom.nom@entreprise.ma" required />
          </label>
          <ErrorText>{error}</ErrorText>
          <button className="primary" disabled={busy}>
            {busy ? 'Envoi…' : 'Recevoir le lien'}
          </button>
        </>
      )}
      <Link to="/connexion">Retour à la connexion</Link>
    </form>
  )
}

const ResetForm = ({ token }: { token: string }) => {
  const { logout } = useAuth()
  const navigate = useNavigate()
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const password = String(form.get('password'))
    if (password !== form.get('confirmation')) return setError('Les deux mots de passe ne sont pas identiques.')
    // le serveur compte des octets : un caractère accentué en vaut deux
    if (new TextEncoder().encode(password).length > 72) return setError('Ce mot de passe est trop long.')
    setBusy(true)
    setError('')
    try {
      await api.resetPassword(token, password)
      // le serveur a fermé toutes les sessions de ce compte
      logout()
      navigate('/connexion', { replace: true, state: { passwordChosen: true } })
    } catch (e) {
      setError((e as Error).message)
      setBusy(false)
    }
  }

  return (
    <form onSubmit={submit}>
      <img src="/logo.svg" alt="Leavora" width={64} height={64} />
      <h1>Choisissez votre mot de passe</h1>
      <p className="muted">Au moins 10 caractères.</p>
      <label>
        Nouveau mot de passe
        <input name="password" type="password" autoComplete="new-password" minLength={10} maxLength={72} required />
      </label>
      <label>
        Confirmation
        <input name="confirmation" type="password" autoComplete="new-password" minLength={10} maxLength={72} required />
      </label>
      <ErrorText>{error}</ErrorText>
      <button className="primary" disabled={busy}>
        {busy ? 'Enregistrement…' : 'Enregistrer'}
      </button>
      <Link to="/mot-de-passe">Demander un nouveau lien</Link>
    </form>
  )
}
