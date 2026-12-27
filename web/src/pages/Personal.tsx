import { useState } from 'react'
import { Link } from 'react-router-dom'
import { api, type LeaveRequest } from '../api'
import { useAuth } from '../auth'
import { monthName, parseDay, toIso, today } from '../format'
import { useLoad } from '../useLoad'
import { Avatar, Card, Empty, Loaded, Page, RequestList } from '../ui'

export const Balances = () => {
  const balances = useLoad(api.balances)
  return (
    <Page title="Mes soldes" subtitle="Ce qu’il vous reste à profiter cette année." photo="accueil">
      <Loaded {...balances}>
        {(list) =>
          list.length === 0 ? (
            <Empty>Aucun solde ouvert.</Empty>
          ) : (
            <div className="grid">
              {list.map((balance) => (
                <Card key={`${balance.type}-${balance.year}`} title={`${balance.type} ${balance.year}`}>
                  <p className="figure">
                    {balance.available} <small>/ {balance.acquired} j</small>
                  </p>
                  <progress value={Math.max(balance.available, 0)} max={Math.max(balance.acquired, 1)} aria-label="Jours disponibles" />
                  <p className="muted">
                    {balance.taken} pris · {balance.pending} en attente
                  </p>
                </Card>
              ))}
            </div>
          )
        }
      </Loaded>
    </Page>
  )
}

const monthDays = (month: string) => {
  const first = parseDay(`${month}-01`)
  const count = new Date(Date.UTC(first.getUTCFullYear(), first.getUTCMonth() + 1, 0)).getUTCDate()
  return {
    offset: (first.getUTCDay() + 6) % 7, // la semaine commence le lundi
    days: Array.from({ length: count }, (_, i) => `${month}-${String(i + 1).padStart(2, '0')}`),
  }
}
const shift = (month: string, by: number) => {
  const date = parseDay(`${month}-01`)
  date.setUTCMonth(date.getUTCMonth() + by)
  return toIso(date).slice(0, 7)
}
const active = (r: LeaveRequest) => r.status === 'APPROUVEE' || r.status === 'EN_ATTENTE'

export const Calendar = () => {
  const requests = useLoad(api.requests)
  const [month, setMonth] = useState(today().slice(0, 7))
  const { offset, days } = monthDays(month)

  return (
    <Page title="Calendrier" subtitle="Vos absences, mois par mois." photo="vacances">
      <Card>
        <div className="month-head">
          <button onClick={() => setMonth(shift(month, -1))} aria-label="Mois précédent">
            ‹
          </button>
          <h2>{monthName(`${month}-01`)}</h2>
          <button onClick={() => setMonth(shift(month, 1))} aria-label="Mois suivant">
            ›
          </button>
        </div>
        <Loaded {...requests}>
          {(list) => (
            <>
              <div className="calendar">
                {['L', 'M', 'M', 'J', 'V', 'S', 'D'].map((name, i) => (
                  <b key={i}>{name}</b>
                ))}
                {Array.from({ length: offset }, (_, i) => (
                  <span key={i} />
                ))}
                {days.map((day, i) => {
                  const request = list.find((r) => active(r) && r.startDate <= day && day <= r.endDate)
                  const weekend = (offset + i) % 7 > 4
                  const tone = request ? (request.status === 'APPROUVEE' ? 'ok' : 'wait') : weekend ? 'muted' : ''
                  return request ? (
                    <Link key={day} className={tone} aria-current={day === today() ? 'date' : undefined} to={`/demandes/${request.id}`} title={request.type}>
                      {i + 1}
                    </Link>
                  ) : (
                    <span key={day} className={tone} aria-current={day === today() ? 'date' : undefined}>
                      {i + 1}
                    </span>
                  )
                })}
              </div>
              <p>
                <span className="badge ok">Acceptée</span> <span className="badge wait">En attente</span> <span className="badge muted">Week-end</span>
              </p>
              <h2>Mes congés ce mois-ci</h2>
              <RequestList
                requests={list.filter((r) => active(r) && r.startDate.slice(0, 7) <= month && r.endDate.slice(0, 7) >= month)}
                empty="Aucun congé sur ce mois."
              />
            </>
          )}
        </Loaded>
      </Card>
    </Page>
  )
}

const NOTIFICATIONS: Record<string, string> = {
  APPROVAL_REQUIRED: 'Une demande attend votre validation.',
  REQUEST_APPROVED: 'Votre demande de congé a été acceptée.',
  REQUEST_REJECTED: 'Votre demande de congé a été refusée.',
}
const moment = new Intl.DateTimeFormat('fr-FR', { dateStyle: 'medium', timeStyle: 'short' })

export const Notifications = () => {
  const notifications = useLoad(api.notifications)
  return (
    <Page title="Notifications" photo="connexion">
      <Card>
        <Loaded {...notifications}>
          {(list) =>
            list.length === 0 ? (
              <Empty>Aucune notification.</Empty>
            ) : (
              <ul className="rows">
                {list.map((n) => (
                  <li key={n.id}>
                    <Link to={n.type === 'APPROVAL_REQUIRED' ? '/equipe' : n.requestId ? `/demandes/${n.requestId}` : '/'}>
                      <span>
                        <strong>{NOTIFICATIONS[n.type] ?? 'Nouvelle notification'}</strong>
                        <span className="muted">{moment.format(new Date(n.createdAt))}</span>
                      </span>
                    </Link>
                  </li>
                ))}
              </ul>
            )
          }
        </Loaded>
      </Card>
    </Page>
  )
}

const ROLES: Record<string, string> = {
  EMPLOYEE: 'Employé',
  MANAGER: 'Manager',
  HR: 'Ressources humaines',
  COMPANY_ADMIN: 'Administrateur',
  SUPER_ADMIN: 'Super administrateur',
}

export const Profile = () => {
  const { user, logout } = useAuth()
  return (
    <Page title="Mon profil" photo="connexion">
      <Card>
        <div className="person">
          <Avatar name={user?.name ?? ''} />
          <strong>{user?.name}</strong>
        </div>
        <dl>
          <dt>E-mail</dt>
          <dd>{user?.email}</dd>
          <dt>Rôles</dt>
          <dd>{user?.roles.map((role) => ROLES[role] ?? role).join(', ')}</dd>
        </dl>
        <button className="danger" onClick={logout}>
          Se déconnecter
        </button>
      </Card>
    </Page>
  )
}
