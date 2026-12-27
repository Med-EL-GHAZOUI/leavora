import { useLayoutEffect, useRef, useState } from 'react'
import { Link, NavLink, Outlet, useLocation } from 'react-router-dom'
import { useAuth } from './auth'

const Icon = ({ path }: { path: string }) => (
  <svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <path d={path} />
  </svg>
)

export const Layout = () => {
  const { user, isHr, isValidator, logout } = useAuth()
  const managesPeople = isHr || Boolean(user?.roles.includes('MANAGER'))
  const { pathname } = useLocation()
  const menu = useRef<HTMLDivElement>(null)
  const [pill, setPill] = useState<{ x: number; width: number }>()

  // Place la pastille sous le lien actif ; elle glisse d'un lien à l'autre.
  useLayoutEffect(() => {
    const list = menu.current
    if (!list) return
    const place = () => {
      const active = list.querySelector<HTMLElement>('a.active')
      setPill(active ? { x: active.offsetLeft, width: active.offsetWidth } : undefined)
    }
    place()
    list.querySelector('a.active')?.scrollIntoView({ block: 'nearest', inline: 'nearest' })
    // Recalcule quand la fenêtre change ou quand la police finit de charger.
    const observer = new ResizeObserver(place)
    list.querySelectorAll('a').forEach((link) => observer.observe(link))
    observer.observe(list)
    return () => observer.disconnect()
  }, [pathname, isHr, isValidator, managesPeople])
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
  ]
  return (
    <div className="shell">
      <nav aria-label="Navigation principale">
        <span className="brand">
          <img src="/logo.svg" alt="" width={32} height={32} />
          Leavora
        </span>
        <div className="links" ref={menu}>
          {pill && (
            <span className="pill" aria-hidden="true" style={{ width: pill.width, transform: `translateX(${pill.x}px)` }} />
          )}
          {links
            .filter((link) => link.show)
            .map((link) => (
              <NavLink key={link.to} to={link.to} end={link.to === '/'}>
                {link.label}
              </NavLink>
            ))}
        </div>
        <div className="account">
          <Link className="new-request" to="/nouvelle" title="Nouvelle demande" aria-label="Nouvelle demande">
            <Icon path="M12 5v14M5 12h14" />
            <span>Nouvelle demande</span>
          </Link>
          <NavLink className="me" to="/profil" title={`Mon profil (${user?.email})`} aria-label="Mon profil">
            <b aria-hidden="true">{user?.name.charAt(0)}</b>
            <span>{user?.name}</span>
          </NavLink>
          <button className="logout" onClick={logout} title="Se déconnecter" aria-label="Se déconnecter">
            <Icon path="M9 4H5v16h4M16 8l4 4-4 4M20 12H9" />
            <span>Déconnexion</span>
          </button>
        </div>
      </nav>
      <main key={pathname}>
        <Outlet />
      </main>
    </div>
  )
}
