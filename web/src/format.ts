import type { Status } from './api'

// Les dates de l'API sont des jours sans heure : on les traite en UTC pour éviter tout décalage.
export const parseDay = (iso: string) => new Date(`${iso}T00:00:00Z`)
export const toIso = (date: Date) => date.toISOString().slice(0, 10)
export const today = () => {
  const now = new Date()
  return toIso(new Date(Date.UTC(now.getFullYear(), now.getMonth(), now.getDate())))
}

const format = (options: Intl.DateTimeFormatOptions) => {
  const formatter = new Intl.DateTimeFormat('fr-FR', { timeZone: 'UTC', ...options })
  return (iso: string) => formatter.format(parseDay(iso))
}
export const longDay = format({ day: 'numeric', month: 'long', year: 'numeric' })
export const shortDay = format({ day: 'numeric', month: 'long' })
export const monthName = format({ month: 'long', year: 'numeric' })

export const period = (start: string, end: string) => (start === end ? longDay(start) : `${shortDay(start)} – ${longDay(end)}`)
export const dayCount = (days: number) => `${days.toLocaleString('fr-FR')} jour${days > 1 ? 's' : ''}`

export const STATUS: Record<Status, { label: string; tone: string }> = {
  BROUILLON: { label: 'Brouillon', tone: 'muted' },
  EN_ATTENTE: { label: 'En attente', tone: 'wait' },
  APPROUVEE: { label: 'Acceptée', tone: 'ok' },
  REFUSEE: { label: 'Refusée', tone: 'no' },
  ANNULEE: { label: 'Annulée', tone: 'muted' },
}
