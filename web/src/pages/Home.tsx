import { Link } from 'react-router-dom'
import { api } from '../api'
import { useAuth } from '../auth'
import { dayCount, period, today } from '../format'
import { useLoad } from '../useLoad'
import { Badge, Card, Empty, Loaded, Page, RequestList } from '../ui'

export const Home = () => {
  const { user } = useAuth()
  const balances = useLoad(api.balances)
  const requests = useLoad(api.requests)

  return (
    <Page
      title={`Bonjour, ${user?.name}`}
      subtitle="Planifiez vos congés et suivez vos demandes en un coup d’œil."
      photo="accueil"
      action={
        <Link className="button primary" to="/nouvelle">
          Nouvelle demande
        </Link>
      }
    >
      <div className="grid">
        <Card title="Mon solde">
          <Loaded {...balances}>
            {(list) =>
              list.length === 0 ? (
                <Empty>Aucun solde ouvert.</Empty>
              ) : (
                <>
                  <p className="figure">
                    {list[0].available} <small>jours disponibles</small>
                  </p>
                  <p className="muted">
                    {list[0].type} {list[0].year} : {dayCount(list[0].acquired)} acquis, {list[0].taken} pris, {list[0].pending} en attente
                  </p>
                  <Link to="/soldes">Détail des soldes</Link>
                </>
              )
            }
          </Loaded>
        </Card>
        <Card title="Prochain congé">
          <Loaded {...requests}>
            {(list) => {
              const next = list
                .filter((r) => r.endDate >= today() && (r.status === 'APPROUVEE' || r.status === 'EN_ATTENTE'))
                .sort((a, b) => a.startDate.localeCompare(b.startDate))[0]
              if (!next) return <Empty>Aucun congé prévu.</Empty>
              return (
                <>
                  <p>
                    <strong>{next.type}</strong> · {dayCount(next.days)}
                  </p>
                  <p className="muted">{period(next.startDate, next.endDate)}</p>
                  <Badge status={next.status} />
                </>
              )
            }}
          </Loaded>
        </Card>
      </div>
      <Card title="Dernières demandes">
        <Loaded {...requests}>{(list) => <RequestList requests={list.slice(0, 3)} empty="Vous n’avez pas encore de demande." />}</Loaded>
      </Card>
    </Page>
  )
}
