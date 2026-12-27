import { useState } from 'react'
import { api, type Approval } from '../api'
import { dayCount, period } from '../format'
import { useLoad } from '../useLoad'
import { Avatar, Card, Empty, ErrorText, Loaded, Page } from '../ui'

export const Team = () => {
  const approvals = useLoad(api.approvals)
  return (
    <Page title="Demandes à valider" subtitle="Les demandes de votre équipe qui attendent votre décision." photo="equipe">
      <Loaded {...approvals}>
        {(list) =>
          list.length === 0 ? (
            <Empty>Aucune demande n’attend votre décision.</Empty>
          ) : (
            list.map((approval) => <ApprovalCard key={approval.approvalId} approval={approval} onDone={approvals.reload} />)
          )
        }
      </Loaded>
    </Page>
  )
}

const ApprovalCard = ({ approval, onDone }: { approval: Approval; onDone: () => void }) => {
  const [refusing, setRefusing] = useState(false)
  const [comment, setComment] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  const decide = async (decision: 'approve' | 'reject') => {
    setBusy(true)
    setError('')
    try {
      await api.decide(approval.approvalId, decision, comment.trim() || undefined)
      onDone()
    } catch (e) {
      setError((e as Error).message)
      setBusy(false)
    }
  }

  return (
    <Card>
      <div className="person">
        <Avatar name={approval.employee} />
        <h2>{approval.employee}</h2>
      </div>
      <p>
        <strong>{approval.type}</strong> · {period(approval.startDate, approval.endDate)} · {dayCount(approval.days)}
      </p>
      <p className="muted">
        Étape {approval.step} · {approval.reason || 'Sans motif'}
      </p>
      <ErrorText>{error}</ErrorText>
      {refusing ? (
        <form
          onSubmit={(e) => {
            e.preventDefault()
            if (comment.trim()) void decide('reject')
          }}
        >
          <label>
            Motif du refus (obligatoire)
            <textarea value={comment} onChange={(e) => setComment(e.target.value)} maxLength={1000} rows={3} required autoFocus />
          </label>
          <p className="muted">Le motif est enregistré et les jours réservés sont libérés.</p>
          <div className="actions">
            <button className="danger" disabled={busy || !comment.trim()}>
              Confirmer le refus
            </button>
            <button type="button" onClick={() => setRefusing(false)}>
              Retour
            </button>
          </div>
        </form>
      ) : (
        <div className="actions">
          <button onClick={() => setRefusing(true)} disabled={busy}>
            Refuser
          </button>
          <button className="primary" onClick={() => decide('approve')} disabled={busy}>
            Approuver
          </button>
        </div>
      )}
    </Card>
  )
}
