import { useState } from 'react'
import { api, type Absence, type Total } from '../api'
import { dayCount, monthName, period, today } from '../format'
import { useLoad } from '../useLoad'
import { Badge, Card, Empty, Loaded, Page } from '../ui'

export const Dashboard = () => {
  const thisYear = Number(today().slice(0, 4))
  const [year, setYear] = useState(thisYear)
  const dashboard = useLoad(() => api.dashboard(year), year)

  return (
    <Page
      title="Tableau de bord"
      subtitle="La vie de vos équipes, en chiffres."
      photo="equipe"
      action={
        <label className="check">
          Année
          <select value={year} onChange={(e) => setYear(Number(e.target.value))}>
            {[thisYear + 1, thisYear, thisYear - 1].map((y) => (
              <option key={y}>{y}</option>
            ))}
          </select>
        </label>
      }
    >
      <Loaded {...dashboard}>
        {(data) => (
          <>
            <p className="muted">{data.scope === 'COMPANY' ? 'Toute l’entreprise' : 'Mon équipe (collaborateurs directs)'}</p>
            <div className="grid">
              <Card title="Effectif">
                <p className="figure">{data.headcount}</p>
              </Card>
              <Card title="Absents aujourd’hui">
                <p className="figure">{data.absentToday.length}</p>
              </Card>
              <Card title="Demandes en attente">
                <p className="figure">{data.pendingRequests}</p>
              </Card>
              <Card title={`Jours approuvés en ${data.year}`}>
                <p className="figure">{data.approvedDays.toLocaleString('fr-FR')}</p>
              </Card>
            </div>
            <div className="grid">
              <Card title="Qui est absent">
                <Absences list={data.absentToday} empty="Tout le monde est présent." />
              </Card>
              <Card title="Dans les 30 prochains jours">
                <Absences list={data.upcoming} empty="Aucune absence prévue." />
              </Card>
            </div>
            <Card title="Jours approuvés par département">
              <Bars totals={data.byDepartment} />
            </Card>
            <Card title="Jours approuvés par type de congé">
              <Bars totals={data.byType} />
            </Card>
            <Card title="Jours approuvés par mois de début">
              <Bars
                totals={data.byMonth.map((m) => ({
                  name: monthName(`${data.year}-${String(m.month).padStart(2, '0')}-01`),
                  days: m.days,
                }))}
              />
            </Card>
          </>
        )}
      </Loaded>
    </Page>
  )
}

const Absences = ({ list, empty }: { list: Absence[]; empty: string }) =>
  list.length === 0 ? (
    <Empty>{empty}</Empty>
  ) : (
    <ul className="rows">
      {list.map((a) => (
        <li key={`${a.employee}-${a.startDate}`} className="row">
          <span>
            <strong>{a.employee}</strong>
            <span className="muted">
              {a.type} · {period(a.startDate, a.endDate)} · {dayCount(a.days)}
            </span>
          </span>
          <Badge status={a.status} />
        </li>
      ))}
    </ul>
  )

const Bars = ({ totals }: { totals: Total[] }) => {
  if (totals.length === 0) return <Empty>Aucun congé approuvé sur l’année.</Empty>
  const max = Math.max(...totals.map((t) => t.days))
  return (
    <>
      {totals.map((t) => (
        <div key={t.name} className="bar">
          <span>{t.name}</span>
          <progress value={t.days} max={max} aria-label={t.name} />
          <strong>{t.days.toLocaleString('fr-FR')}</strong>
        </div>
      ))}
    </>
  )
}
