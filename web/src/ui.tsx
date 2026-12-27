import type { ReactNode } from 'react'
import { Link } from 'react-router-dom'
import type { LeaveRequest, Status } from './api'
import { dayCount, period, STATUS } from './format'

export type Photo = 'accueil' | 'vacances' | 'equipe' | 'connexion'

type PageProps = { title: string; photo: Photo; subtitle?: string; action?: ReactNode; children: ReactNode }

export const Page = ({ title, photo, subtitle, action, children }: PageProps) => (
  <>
    <header className="hero">
      <img src={`/images/${photo}.jpg`} alt="" />
      <div>
        <h1>{title}</h1>
        {subtitle && <p>{subtitle}</p>}
      </div>
      {action}
    </header>
    {children}
  </>
)

export const Avatar = ({ name }: { name: string }) => (
  <span className="avatar" aria-hidden="true">
    {name
      .split(' ')
      .slice(0, 2)
      .map((part) => part.charAt(0).toUpperCase())
      .join('')}
  </span>
)

export const Card = ({ title, children }: { title?: string; children: ReactNode }) => (
  <section className="card">
    {title && <h2>{title}</h2>}
    {children}
  </section>
)

export const Badge = ({ status }: { status: Status }) => <span className={`badge ${STATUS[status].tone}`}>{STATUS[status].label}</span>

export const ErrorText = ({ children }: { children?: string }) =>
  children ? (
    <p className="error" role="alert">
      {children}
    </p>
  ) : null

export const Empty = ({ children }: { children: ReactNode }) => <p className="muted">{children}</p>

/** Affiche le contenu quand les données sont là, sinon l'attente ou l'erreur. */
export const Loaded = <T,>({ data, error, children }: { data?: T; error?: string; children: (data: T) => ReactNode }) => {
  if (error) return <ErrorText>{error}</ErrorText>
  if (data === undefined) return <p className="muted">Chargement…</p>
  return <>{children(data)}</>
}

export const DemoNotice = ({ children }: { children: ReactNode }) => (
  <p className="notice">
    <strong>Aperçu.</strong> {children}
  </p>
)

export const RequestList = ({ requests, empty }: { requests: LeaveRequest[]; empty: string }) =>
  requests.length === 0 ? (
    <Empty>{empty}</Empty>
  ) : (
    <ul className="rows">
      {requests.map((request) => (
        <li key={request.id}>
          <Link to={`/demandes/${request.id}`}>
            <span>
              <strong>{request.type}</strong>
              <span className="muted">
                {period(request.startDate, request.endDate)} · {dayCount(request.days)}
              </span>
            </span>
            <Badge status={request.status} />
          </Link>
        </li>
      ))}
    </ul>
  )
