import { useState } from 'react'
import { Link, useLocation, useParams } from 'react-router-dom'
import { api, type LeaveRequest, type Status } from '../api'
import { dayCount, period, today } from '../format'
import { useLoad } from '../useLoad'
import { Badge, Card, ErrorText, Loaded, Page, RequestList } from '../ui'

const FILTERS: { label: string; status?: Status }[] = [
  { label: 'Toutes' },
  { label: 'En attente', status: 'EN_ATTENTE' },
  { label: 'Acceptées', status: 'APPROUVEE' },
  { label: 'Refusées', status: 'REFUSEE' },
]

export const Requests = () => {
  const requests = useLoad(api.requests)
  const [status, setStatus] = useState<Status>()

  return (
    <Page
      title="Mes demandes"
      subtitle="Suivez l’avancement de chacune de vos demandes."
      photo="vacances"
      action={
        <Link className="button primary" to="/nouvelle">
          Nouvelle demande
        </Link>
      }
    >
      <div className="tabs" role="group" aria-label="Filtrer par statut">
        {FILTERS.map((filter) => (
          <button key={filter.label} aria-pressed={status === filter.status} onClick={() => setStatus(filter.status)}>
            {filter.label}
          </button>
        ))}
      </div>
      <Card>
        <Loaded {...requests}>
          {(list) => <RequestList requests={list.filter((r) => !status || r.status === status)} empty="Aucune demande ici." />}
        </Loaded>
      </Card>
    </Page>
  )
}

export const RequestDetail = () => {
  const { id = '' } = useParams()
  const justSent = Boolean(useLocation().state?.sent)
  const request = useLoad(() => api.request(id), id)

  return (
    <Page title="Détail de la demande" photo="vacances" action={<Link to="/demandes">Mes demandes</Link>}>
      {justSent && (
        <p className="success" role="status">
          Demande envoyée. Votre validateur a été notifié.
        </p>
      )}
      <Loaded {...request}>{(data) => <Detail request={data} onChange={request.reload} />}</Loaded>
    </Page>
  )
}

const Detail = ({ request, onChange }: { request: LeaveRequest; onChange: () => void }) => {
  // le détail est aussi consultable par un validateur : seul l'auteur peut annuler
  const mine = useLoad(api.requests)
  const [confirming, setConfirming] = useState(false)
  const [error, setError] = useState('')
  const own = mine.data?.some((r) => r.id === request.id)
  const cancellable = own && (request.status === 'EN_ATTENTE' || (request.status === 'APPROUVEE' && request.startDate > today()))

  const cancel = async () => {
    setError('')
    try {
      await api.cancel(request.id)
      onChange()
    } catch (e) {
      setError((e as Error).message)
    }
    setConfirming(false)
  }

  const half = [request.startHalfDay && 'début à midi', request.endHalfDay && 'fin à midi'].filter(Boolean).join(', ')

  return (
    <Card>
      <dl>
        <dt>Statut</dt>
        <dd>
          <Badge status={request.status} />
        </dd>
        <dt>Type</dt>
        <dd>{request.type}</dd>
        <dt>Période</dt>
        <dd>
          {period(request.startDate, request.endDate)}
          {half && ` (${half})`}
        </dd>
        <dt>Jours décomptés</dt>
        <dd>{dayCount(request.days)}</dd>
        <dt>Motif</dt>
        <dd>{request.reason || 'Aucun'}</dd>
      </dl>
      <ErrorText>{error}</ErrorText>
      {cancellable &&
        (confirming ? (
          <div className="actions">
            <span>Annuler cette demande ?</span>
            <button className="danger" onClick={cancel}>
              Oui, annuler
            </button>
            <button onClick={() => setConfirming(false)}>Non</button>
          </div>
        ) : (
          <button className="danger" onClick={() => setConfirming(true)}>
            Annuler la demande
          </button>
        ))}
    </Card>
  )
}
