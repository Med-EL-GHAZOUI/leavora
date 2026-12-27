import { StrictMode, type ReactNode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter, Navigate, Route, Routes, useLocation } from 'react-router-dom'
import { AuthProvider, useAuth } from './auth'
import { Layout } from './Layout'
import { Home } from './pages/Home'
import { Dashboard } from './pages/Dashboard'
import { Employees } from './pages/Hr'
import { ForgotPassword, Login } from './pages/Login'
import { NewRequest } from './pages/NewRequest'
import { Balances, Calendar, Notifications, Profile } from './pages/Personal'
import { RequestDetail, Requests } from './pages/Requests'
import { Settings } from './pages/Settings'
import { Team } from './pages/Team'
import './styles.css'

const Private = () => (useAuth().user ? <Layout /> : <Navigate to="/connexion" replace />)
const HrOnly = ({ children }: { children: ReactNode }) => (useAuth().isHr ? children : <Navigate to="/" replace />)

const App = () => (
  // la clé remonte la page à chaque navigation : ses données sont rechargées
  <Routes key={useLocation().pathname}>
    <Route path="/connexion" element={<Login />} />
    <Route path="/mot-de-passe" element={<ForgotPassword />} />
    <Route element={<Private />}>
      <Route index element={<Home />} />
      <Route path="demandes" element={<Requests />} />
      <Route path="demandes/:id" element={<RequestDetail />} />
      <Route path="nouvelle" element={<NewRequest />} />
      <Route path="soldes" element={<Balances />} />
      <Route path="calendrier" element={<Calendar />} />
      <Route path="notifications" element={<Notifications />} />
      <Route path="profil" element={<Profile />} />
      <Route path="equipe" element={<Team />} />
      <Route path="tableau-de-bord" element={<Dashboard />} />
      <Route path="rh/employes" element={<HrOnly><Employees /></HrOnly>} />
      <Route path="parametres" element={<HrOnly><Settings /></HrOnly>} />
    </Route>
    <Route path="*" element={<Navigate to="/" replace />} />
  </Routes>
)

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <BrowserRouter>
      <AuthProvider>
        <App />
      </AuthProvider>
    </BrowserRouter>
  </StrictMode>,
)
