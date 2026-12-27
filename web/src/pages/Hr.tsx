import { useState } from 'react'
import { api } from '../api'
import { longDay } from '../format'
import { useLoad } from '../useLoad'
import { Card, Loaded, Page } from '../ui'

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
