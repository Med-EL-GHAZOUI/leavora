import { createContext, useContext, useEffect, useState, type ReactNode } from 'react'
import { api, onSessionExpired, tokenStore } from './api'

export type User = { email: string; name: string; roles: string[] }
type Auth = {
  user: User | null
  isHr: boolean
  isValidator: boolean
  login: (email: string, password: string) => Promise<void>
  logout: () => void
}

const EMAIL_KEY = 'leavora.email'
const AuthContext = createContext<Auth | null>(null)

// Lecture seule des rôles pour l'affichage : le serveur reste seul juge des droits.
const readUser = (): User | null => {
  const token = tokenStore.get()
  if (!token) return null
  try {
    const claims = JSON.parse(atob(token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')))
    if (claims.exp * 1000 <= Date.now()) return null
    const email = sessionStorage.getItem(EMAIL_KEY) ?? ''
    const local = email.split('@')[0].split('.')[0]
    return { email, name: local.charAt(0).toUpperCase() + local.slice(1), roles: claims.roles ?? [] }
  } catch {
    return null
  }
}

export const AuthProvider = ({ children }: { children: ReactNode }) => {
  const [user, setUser] = useState(readUser)

  const logout = () => {
    tokenStore.clear()
    sessionStorage.removeItem(EMAIL_KEY)
    setUser(null)
  }
  useEffect(() => onSessionExpired(logout), [])

  const login = async (email: string, password: string) => {
    const { accessToken } = await api.login(email, password)
    tokenStore.set(accessToken)
    sessionStorage.setItem(EMAIL_KEY, email)
    setUser(readUser())
  }

  const has = (...roles: string[]) => roles.some((role) => user?.roles.includes(role))
  const value = { user, login, logout, isHr: has('HR', 'COMPANY_ADMIN'), isValidator: has('MANAGER', 'HR') }
  return <AuthContext value={value}>{children}</AuthContext>
}

export const useAuth = () => {
  const auth = useContext(AuthContext)
  if (!auth) throw new Error('AuthProvider manquant')
  return auth
}
