import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { api, type LeaveType, type Period } from '../api'
import { dayCount, today } from '../format'
import { useLoad } from '../useLoad'
import { Card, ErrorText, Loaded, Page } from '../ui'

export const NewRequest = () => {
  const types = useLoad(api.leaveTypes)
  return (
    <Page title="Nouvelle demande" subtitle="Choisissez vos dates, les jours décomptés sont calculés pour vous." photo="accueil">
      <Loaded {...types}>{(list) => (list.length ? <RequestForm types={list} /> : <p>Aucun type de congé configuré.</p>)}</Loaded>
    </Page>
  )
}

const RequestForm = ({ types }: { types: LeaveType[] }) => {
  const navigate = useNavigate()
  const [value, setValue] = useState<Period>({
    leaveTypeId: types[0].id,
    startDate: '',
    endDate: '',
    startHalfDay: false,
    endHalfDay: false,
  })
  const [reason, setReason] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const set = (change: Partial<Period>) => {
    setError('')
    setValue((current) => ({ ...current, ...change }))
  }
  const complete = value.startDate !== '' && value.endDate >= value.startDate

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setBusy(true)
    setError('')
    try {
      const request = await api.submit({ ...value, reason: reason.trim() })
      navigate(`/demandes/${request.id}`, { state: { sent: true } })
    } catch (e) {
      setError((e as Error).message)
      setBusy(false)
    }
  }

  return (
    <Card>
      <form onSubmit={submit}>
        <label>
          Type de congé
          <select value={value.leaveTypeId} onChange={(e) => set({ leaveTypeId: e.target.value })}>
            {types.map((type) => (
              <option key={type.id} value={type.id}>
                {type.name}
              </option>
            ))}
          </select>
        </label>
        <div className="grid">
          <label>
            Du
            <input
              type="date"
              min={today()}
              value={value.startDate}
              onChange={(e) => set({ startDate: e.target.value, endDate: value.endDate || e.target.value })}
              required
            />
          </label>
          <label>
            Au
            <input type="date" min={value.startDate || today()} value={value.endDate} onChange={(e) => set({ endDate: e.target.value })} required />
          </label>
        </div>
        <label className="check">
          <input type="checkbox" checked={value.startHalfDay} onChange={(e) => set({ startHalfDay: e.target.checked })} />
          Commencer à midi le premier jour
        </label>
        <label className="check">
          <input type="checkbox" checked={value.endHalfDay} onChange={(e) => set({ endHalfDay: e.target.checked })} />
          Finir à midi le dernier jour
        </label>
        {complete && <DayPreview key={JSON.stringify(value)} period={value} />}
        <label>
          Motif
          <textarea value={reason} onChange={(e) => setReason(e.target.value)} maxLength={1000} rows={3} />
        </label>
        <ErrorText>{error}</ErrorText>
        <button className="primary" disabled={!complete || busy}>
          {busy ? 'Envoi…' : 'Envoyer la demande'}
        </button>
      </form>
    </Card>
  )
}

const DayPreview = ({ period }: { period: Period }) => {
  const preview = useLoad(() => api.preview(period))
  return (
    <div className="notice" aria-live="polite">
      <Loaded {...preview}>
        {({ days }) => (
          <span>
            Jours décomptés : <strong>{dayCount(days)}</strong> (week-ends et jours fériés exclus selon la politique)
          </span>
        )}
      </Loaded>
    </div>
  )
}
