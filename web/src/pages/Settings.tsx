import { useState, type FormEvent } from 'react'
import { api, type Department, type LeaveTypeConfig, type Policy, type User, type Workflow, type WorkflowStep } from '../api'
import { longDay, today } from '../format'
import { useLoad } from '../useLoad'
import { Card, Empty, ErrorText, Loaded, Page } from '../ui'

const TABS = ['Circuit de validation', 'Types de congé', 'Politiques', 'Jours fériés', 'Départements'] as const

export const Settings = () => {
  const [tab, setTab] = useState<(typeof TABS)[number]>(TABS[0])
  return (
    <Page title="Paramètres" photo="connexion">
      <div className="tabs" role="group" aria-label="Rubrique">
        {TABS.map((name) => (
          <button key={name} aria-pressed={tab === name} onClick={() => setTab(name)}>
            {name}
          </button>
        ))}
      </div>
      {tab === 'Circuit de validation' && <Circuit />}
      {tab === 'Types de congé' && <LeaveTypes />}
      {tab === 'Politiques' && <Policies />}
      {tab === 'Jours fériés' && <Holidays />}
      {tab === 'Départements' && <Departments />}
    </Page>
  )
}

/** Exécute une écriture, affiche son erreur et bloque les doubles envois. */
const useAction = () => {
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const run = async (action: () => Promise<unknown>) => {
    setBusy(true)
    setError('')
    try {
      await action()
      return true
    } catch (e) {
      setError((e as Error).message)
      return false
    } finally {
      setBusy(false)
    }
  }
  return { error, busy, run }
}

/** Formulaire d'ajout ou de modification : lit ses champs, puis se vide après un succès. */
const SaveForm = ({
  title,
  submit,
  onSubmit,
  onCancel,
  children,
}: {
  title: string
  submit: string
  onSubmit: (form: FormData) => Promise<unknown>
  onCancel?: () => void
  children: React.ReactNode
}) => {
  const { error, busy, run } = useAction()
  const send = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const element = event.currentTarget
    if (await run(() => onSubmit(new FormData(element)))) element.reset()
  }
  return (
    <Card title={title}>
      <form onSubmit={send}>
        {children}
        <ErrorText>{error}</ErrorText>
        <div className="actions">
          {onCancel && (
            <button type="button" onClick={onCancel}>
              Annuler
            </button>
          )}
          <button className="primary" disabled={busy}>
            {submit}
          </button>
        </div>
      </form>
    </Card>
  )
}

const text = (form: FormData, name: string) => String(form.get(name) ?? '').trim()

const Circuit = () => {
  // 404 : l'entreprise n'a pas encore de circuit
  const workflow = useLoad(() =>
    api.workflow().catch((e) => {
      if (e.status === 404) return null
      throw e
    }),
  )
  const users = useLoad(api.users)
  return (
    <Loaded {...users}>
      {(accounts) => (
        <Loaded {...workflow}>
          {(current) => <CircuitForm key={current?.id ?? 'new'} current={current} users={accounts} onSaved={workflow.reload} />}
        </Loaded>
      )}
    </Loaded>
  )
}

const KINDS: Record<WorkflowStep['approverKind'], string> = {
  DIRECT_MANAGER: 'Manager direct',
  UPPER_MANAGER: 'Manager du manager',
  HR: 'Responsable RH',
  USER: 'Personne désignée',
}
const NEW_STEP: WorkflowStep = {
  approverKind: 'DIRECT_MANAGER',
  approverUserId: null,
  delegable: false,
  slaDays: null,
  minDays: 0,
  refusalCommentRequired: true,
}

const CircuitForm = ({ current, users, onSaved }: { current: Workflow | null; users: User[]; onSaved: () => void }) => {
  const [name, setName] = useState(current?.name ?? 'Circuit de validation')
  const [steps, setSteps] = useState<(WorkflowStep & { key: number })[]>(() =>
    (current?.steps ?? [NEW_STEP]).map((step, i) => ({ ...step, key: i })),
  )
  const { error, busy, run } = useAction()
  const approvers = users.filter((u) => u.active && u.employeeId)
  const change = (key: number, value: Partial<WorkflowStep>) =>
    setSteps((list) => list.map((s) => (s.key === key ? { ...s, ...value } : s)))
  const move = (index: number) =>
    setSteps((list) => {
      const next = [...list]
      ;[next[index - 1], next[index]] = [next[index], next[index - 1]]
      return next
    })

  const save = async (event: FormEvent) => {
    event.preventDefault()
    const body = steps.map(({ key, position, ...step }) => step)
    if (await run(() => api.saveWorkflow(name.trim(), body))) onSaved()
  }

  return (
    <form onSubmit={save}>
      <p className="notice">
        {current ? `Version ${current.version} en vigueur. ` : 'Aucun circuit enregistré. '}
        Enregistrer crée une nouvelle version : les demandes en cours terminent sur l’ancienne.
      </p>
      <Card>
        <label>
          Nom du circuit
          <input value={name} onChange={(e) => setName(e.target.value)} maxLength={120} required />
        </label>
      </Card>
      {steps.map((step, i) => (
        <Card key={step.key} title={`Étape ${i + 1}`}>
          <div className="grid">
            <label>
              Validateur
              <select
                value={step.approverKind}
                onChange={(e) => change(step.key, { approverKind: e.target.value as WorkflowStep['approverKind'], approverUserId: null })}
              >
                {Object.entries(KINDS).map(([value, label]) => (
                  <option key={value} value={value}>
                    {label}
                  </option>
                ))}
              </select>
            </label>
            {step.approverKind === 'USER' && (
              <label>
                Personne
                <select value={step.approverUserId ?? ''} onChange={(e) => change(step.key, { approverUserId: e.target.value })} required>
                  <option value="">Choisir…</option>
                  {approvers.map((u) => (
                    <option key={u.id} value={u.id}>
                      {u.email}
                    </option>
                  ))}
                </select>
              </label>
            )}
            <label>
              À partir de (jours)
              <input type="number" min={0} step={0.5} value={step.minDays} onChange={(e) => change(step.key, { minDays: Number(e.target.value) })} />
            </label>
            <label>
              Délai de réponse (jours)
              <input type="number" min={1} value={step.slaDays ?? ''} onChange={(e) => change(step.key, { slaDays: e.target.value ? Number(e.target.value) : null })} />
            </label>
          </div>
          <label className="check">
            <input type="checkbox" checked={step.delegable} onChange={(e) => change(step.key, { delegable: e.target.checked })} />
            Délégation autorisée
          </label>
          <label className="check">
            <input type="checkbox" checked={step.refusalCommentRequired} onChange={(e) => change(step.key, { refusalCommentRequired: e.target.checked })} />
            Motif obligatoire en cas de refus
          </label>
          <div className="actions">
            <button type="button" onClick={() => move(i)} disabled={i === 0}>
              Monter
            </button>
            <button type="button" className="danger" disabled={steps.length === 1} onClick={() => setSteps(steps.filter((s) => s.key !== step.key))}>
              Retirer
            </button>
          </div>
        </Card>
      ))}
      <ErrorText>{error}</ErrorText>
      <div className="actions">
        <button
          type="button"
          disabled={steps.length >= 10}
          onClick={() => setSteps([...steps, { ...NEW_STEP, key: Math.max(...steps.map((s) => s.key)) + 1 }])}
        >
          Ajouter une étape
        </button>
        <button className="primary" disabled={busy}>
          Enregistrer le circuit
        </button>
      </div>
    </form>
  )
}

const LeaveTypes = () => {
  const types = useLoad(api.typeSettings)
  const [editing, setEditing] = useState<LeaveTypeConfig>()
  const [saved, setSaved] = useState('')

  const save = async (form: FormData) => {
    const name = text(form, 'name')
    const requiresAttachment = form.has('requiresAttachment')
    if (editing) await api.updateType(editing.id, { name, requiresAttachment, active: form.has('active') })
    else await api.createType({ code: text(form, 'code').toUpperCase(), name, requiresAttachment, deductsBalance: form.has('deductsBalance') })
    setSaved(`« ${name} » enregistré.`)
    setEditing(undefined)
    types.reload()
  }

  return (
    <>
      {saved && (
        <p className="success" role="status">
          {saved}
        </p>
      )}
      <Card title="Types de congé">
        <Loaded {...types}>
          {(list) =>
            list.length === 0 ? (
              <Empty>Aucun type de congé.</Empty>
            ) : (
              <ul className="rows">
                {list.map((type) => (
                  <li key={type.id} className="row">
                    <span>
                      <strong>{type.name}</strong>
                      <span className="muted">
                        {type.code} · {type.deductsBalance ? 'déduit du solde' : 'sans solde'}
                        {type.requiresAttachment && ' · justificatif'}
                        {!type.active && ' · désactivé'}
                      </span>
                    </span>
                    <button onClick={() => setEditing(type)}>Modifier</button>
                  </li>
                ))}
              </ul>
            )
          }
        </Loaded>
      </Card>
      <SaveForm
        key={editing?.id ?? 'new'}
        title={editing ? `Modifier « ${editing.name} »` : 'Nouveau type'}
        submit={editing ? 'Enregistrer' : 'Ajouter'}
        onSubmit={save}
        onCancel={editing && (() => setEditing(undefined))}
      >
        {!editing && (
          <label>
            Code (majuscules, chiffres, _)
            <input name="code" pattern="[A-Za-z0-9_]{2,30}" required />
          </label>
        )}
        <label>
          Libellé
          <input name="name" defaultValue={editing?.name} maxLength={120} required />
        </label>
        {!editing && (
          <label className="check">
            <input type="checkbox" name="deductsBalance" defaultChecked />
            Déduit du solde (non modifiable ensuite)
          </label>
        )}
        <label className="check">
          <input type="checkbox" name="requiresAttachment" defaultChecked={editing?.requiresAttachment} />
          Justificatif obligatoire
        </label>
        {editing && (
          <>
            <label className="check">
              <input type="checkbox" name="active" defaultChecked={editing.active} />
              Actif
            </label>
          </>
        )}
      </SaveForm>
    </>
  )
}

const MODES = { WORKING: 'jours ouvrés', CALENDAR: 'jours calendaires' }

const Policies = () => {
  const policies = useLoad(api.policies)
  const types = useLoad(api.leaveTypes)

  const save = async (form: FormData) => {
    await api.createPolicy({
      leaveTypeId: text(form, 'leaveTypeId'),
      name: text(form, 'name'),
      daysPerMonth: Number(text(form, 'daysPerMonth')),
      maxCarryOver: Number(text(form, 'maxCarryOver')),
      countingMode: text(form, 'countingMode') as Policy['countingMode'],
      validFrom: text(form, 'validFrom'),
    })
    policies.reload()
  }

  return (
    <Loaded {...types}>
      {(leaveTypes) => (
        <>
          <Card title="Politiques">
            <Loaded {...policies}>
              {(list) =>
                list.length === 0 ? (
                  <Empty>Aucune politique.</Empty>
                ) : (
                  <ul className="rows">
                    {list.map((p) => (
                      <li key={p.id} className="row">
                        <span>
                          <strong>
                            {p.name} · version {p.version}
                          </strong>
                          <span className="muted">
                            {leaveTypes.find((t) => t.id === p.leaveTypeId)?.name ?? 'Type désactivé'} · {p.daysPerMonth} j/mois · report max{' '}
                            {p.maxCarryOver} j · {MODES[p.countingMode]} · dès le {longDay(p.validFrom)}
                          </span>
                        </span>
                      </li>
                    ))}
                  </ul>
                )
              }
            </Loaded>
          </Card>
          <SaveForm title="Nouvelle politique ou version" submit="Enregistrer" onSubmit={save}>
            <p className="muted">Reprendre le nom d’une politique du même type crée sa version suivante.</p>
            <label>
              Type de congé
              <select name="leaveTypeId" required>
                {leaveTypes.map((type) => (
                  <option key={type.id} value={type.id}>
                    {type.name}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Nom
              <input name="name" maxLength={120} required />
            </label>
            <div className="grid">
              <label>
                Jours acquis par mois
                <input name="daysPerMonth" type="number" min={0} max={31} step={0.01} defaultValue={1.5} required />
              </label>
              <label>
                Report maximal (jours)
                <input name="maxCarryOver" type="number" min={0} max={999} step={0.01} defaultValue={0} required />
              </label>
              <label>
                Décompte
                <select name="countingMode">
                  <option value="WORKING">Jours ouvrés</option>
                  <option value="CALENDAR">Jours calendaires</option>
                </select>
              </label>
              <label>
                Prend effet le
                <input name="validFrom" type="date" required />
              </label>
            </div>
          </SaveForm>
        </>
      )}
    </Loaded>
  )
}

const Holidays = () => {
  const thisYear = Number(today().slice(0, 4))
  const [year, setYear] = useState(thisYear)
  const holidays = useLoad(() => api.holidays(year), year)
  const { error, run } = useAction()

  const save = async (form: FormData) => {
    const date = text(form, 'date')
    await api.createHoliday({ date, label: text(form, 'label') })
    setYear(Number(date.slice(0, 4)))
    holidays.reload()
  }

  return (
    <>
      <Card title="Jours fériés">
        <label>
          Année
          <select value={year} onChange={(e) => setYear(Number(e.target.value))}>
            {[thisYear - 1, thisYear, thisYear + 1, thisYear + 2].map((y) => (
              <option key={y}>{y}</option>
            ))}
          </select>
        </label>
        <ErrorText>{error}</ErrorText>
        <Loaded {...holidays}>
          {(list) =>
            list.length === 0 ? (
              <Empty>Aucun jour férié saisi.</Empty>
            ) : (
              <ul className="rows">
                {list.map((h) => (
                  <li key={h.id} className="row">
                    <span>
                      <strong>{h.label}</strong>
                      <span className="muted">{longDay(h.date)}</span>
                    </span>
                    <button
                      className="danger"
                      aria-label={`Supprimer ${h.label} du ${longDay(h.date)}`}
                      onClick={async () => {
                        if (window.confirm(`Supprimer « ${h.label} » du ${longDay(h.date)} ?`) && (await run(() => api.deleteHoliday(h.id)))) holidays.reload()
                      }}
                    >
                      Supprimer
                    </button>
                  </li>
                ))}
              </ul>
            )
          }
        </Loaded>
      </Card>
      <SaveForm title="Ajouter un jour férié" submit="Ajouter" onSubmit={save}>
        <label>
          Date
          <input name="date" type="date" required />
        </label>
        <label>
          Libellé
          <input name="label" maxLength={120} required />
        </label>
        <p className="muted">Les demandes déjà envoyées ne sont pas recalculées.</p>
      </SaveForm>
    </>
  )
}

const Departments = () => {
  const departments = useLoad(api.departments)
  const [editing, setEditing] = useState<Department>()
  const { error, run } = useAction()

  const save = async (form: FormData) => {
    const body = { name: text(form, 'name'), minPresent: Number(text(form, 'minPresent')), headEmployeeId: editing?.headEmployeeId ?? null }
    await (editing ? api.updateDepartment(editing.id, body) : api.createDepartment(body))
    setEditing(undefined)
    departments.reload()
  }

  return (
    <>
      <Card title="Départements">
        <ErrorText>{error}</ErrorText>
        <Loaded {...departments}>
          {(list) => (
            <ul className="rows">
              {list.map((d) => (
                <li key={d.id} className="row">
                  <span>
                    <strong>{d.name}</strong>
                    <span className="muted">
                      Présence minimale : {d.minPresent}
                      {!d.active && ' · désactivé'}
                    </span>
                  </span>
                  {d.active && (
                    <span className="actions">
                      <button onClick={() => setEditing(d)}>Modifier</button>
                      <button
                        className="danger"
                        onClick={async () => {
                          if (window.confirm(`Désactiver « ${d.name} » ?`) && (await run(() => api.deactivateDepartment(d.id)))) departments.reload()
                        }}
                      >
                        Désactiver
                      </button>
                    </span>
                  )}
                </li>
              ))}
            </ul>
          )}
        </Loaded>
      </Card>
      <SaveForm
        key={editing?.id ?? 'new'}
        title={editing ? `Modifier « ${editing.name} »` : 'Nouveau département'}
        submit={editing ? 'Enregistrer' : 'Ajouter'}
        onSubmit={save}
        onCancel={editing && (() => setEditing(undefined))}
      >
        <label>
          Nom
          <input name="name" defaultValue={editing?.name} maxLength={120} required />
        </label>
        <label>
          Présence minimale
          <input name="minPresent" type="number" min={0} defaultValue={editing?.minPresent ?? 0} required />
        </label>
      </SaveForm>
    </>
  )
}
