import { useState } from 'react'
import { api } from '../api'
import { longDay } from '../format'
import { useLoad } from '../useLoad'
import { Card, DemoNotice, Loaded, Page } from '../ui'

// Chiffres fictifs repris de la maquette : l'API de statistiques n'existe pas encore.
const BY_DEPARTMENT: [string, number][] = [
  ['Développement', 74],
  ['Commercial', 51],
  ['Production', 43],
  ['Finance', 22],
  ['Marketing', 14],
  ['RH', 8],
]

export const Dashboard = () => {
  const employees = useLoad(() => api.employees(0))
  const approvals = useLoad(api.approvals)
  return (
    <Page title="Tableau de bord RH">
      <div className="grid">
        <Card title="Employés">
          <Loaded {...employees}>{(page) => <p className="figure">{page.total}</p>}</Loaded>
        </Card>
        <Card title="À traiter par vous">
          <Loaded {...approvals}>{(list) => <p className="figure">{list.length}</p>}</Loaded>
        </Card>
      </div>
      <Card title="Absences par département (jours)">
        <DemoNotice>Données fictives : les statistiques ne sont pas encore fournies par le serveur.</DemoNotice>
        {BY_DEPARTMENT.map(([name, days]) => (
          <div key={name} className="bar">
            <span>{name}</span>
            <progress value={days} max={BY_DEPARTMENT[0][1]} />
            <strong>{days}</strong>
          </div>
        ))}
      </Card>
    </Page>
  )
}

export const Employees = () => {
  const [page, setPage] = useState(0)
  const employees = useLoad(() => api.employees(page), page)
  return (
    <Page title="Employés">
      <Card>
        <Loaded {...employees}>
          {({ items, total }) => (
            <>
              <div className="table">
                <table>
                  <thead>
                    <tr>
                      <th>Matricule</th>
                      <th>Nom</th>
                      <th>Poste</th>
                      <th>Embauche</th>
                    </tr>
                  </thead>
                  <tbody>
                    {items.map((e) => (
                      <tr key={e.id}>
                        <td>{e.matricule}</td>
                        <td>
                          {e.firstName} {e.lastName}
                        </td>
                        <td>{e.position ?? '—'}</td>
                        <td>{longDay(e.hireDate)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <div className="actions">
                <button onClick={() => setPage(page - 1)} disabled={page === 0}>
                  Précédent
                </button>
                <span className="muted">{total} employé(s)</span>
                <button onClick={() => setPage(page + 1)} disabled={(page + 1) * 20 >= total}>
                  Suivant
                </button>
              </div>
            </>
          )}
        </Loaded>
      </Card>
    </Page>
  )
}

export const Workflows = () => (
  <Page title="Circuit de validation">
    <DemoNotice>Circuit d’exemple, en lecture seule : sa configuration depuis le web n’est pas encore possible.</DemoNotice>
    <Card>
      <ol className="steps">
        <li>
          <strong>Employé</strong>
          <span className="muted">Soumet la demande</span>
        </li>
        <li>
          <strong>Étape 1 · Manager direct</strong>
          <span className="muted">Délégation autorisée</span>
        </li>
        <li>
          <strong>Étape 2 · Responsable RH</strong>
          <span className="muted">Validation finale</span>
        </li>
        <li>
          <strong>Approbation</strong>
          <span className="muted">Solde débité, employé notifié</span>
        </li>
      </ol>
    </Card>
  </Page>
)
