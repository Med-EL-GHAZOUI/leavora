import { NavLink, Outlet } from 'react-router-dom'
import { useAuth } from './auth'

export const Layout = () => {
  const { user, isHr, isValidator } = useAuth()
  const managesPeople = isHr || Boolean(user?.roles.includes('MANAGER'))
  const links = [
    { to: '/', label: 'Accueil', show: true },
    { to: '/demandes', label: 'Demandes', show: true },
    { to: '/calendrier', label: 'Calendrier', show: true },
    { to: '/soldes', label: 'Soldes', show: true },
    { to: '/equipe', label: 'Validations', show: isValidator },
    { to: '/tableau-de-bord', label: 'Tableau de bord', show: managesPeople },
    { to: '/rh/employes', label: 'Employés', show: isHr },
    { to: '/parametres', label: 'Paramètres', show: isHr },
    { to: '/notifications', label: 'Notifications', show: true },
    { to: '/profil', label: 'Profil', show: true },
  ]
  return (
    <div className="shell">
      <nav aria-label="Navigation principale">
        <span className="brand">
          <img src="/logo.svg" alt="" width={32} height={32} />
          Leavora
        </span>
        {links
          .filter((link) => link.show)
          .map((link) => (
            <NavLink key={link.to} to={link.to} end={link.to === '/'}>
              {link.label}
            </NavLink>
          ))}
      </nav>
      <main>
        <Outlet />
      </main>
    </div>
  )
}
