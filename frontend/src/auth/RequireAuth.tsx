import { Navigate, Outlet, useLocation } from 'react-router-dom'
import { useAuth } from './AuthContext.tsx'

interface RequireAuthProps {
  /** admin = area do administrador geral; armazem = area operacional. */
  area: 'admin' | 'armazem'
  rotaLogin?: string
}

/** Protege rotas: sem login volta ao login da area; perfil na area errada e redirecionado. */
export function RequireAuth({ area, rotaLogin = area === 'admin' ? '/admin/login' : '/login' }: RequireAuthProps) {
  const { usuario } = useAuth()
  const location = useLocation()
  const destino = location.pathname + location.search

  if (!usuario) {
    return (
      <Navigate
        to={rotaLogin}
        replace
        state={{ from: destino }}
      />
    )
  }
  const ehMaster = usuario.perfil === 'MASTER'
  if (area === 'admin' && !ehMaster) {
    return <Navigate to="/" replace />
  }
  if (area === 'armazem' && ehMaster) {
    return <Navigate to="/admin" replace />
  }
  if (usuario.trocaSenhaObrigatoria && location.pathname !== '/alterar-senha') {
    return <Navigate to="/alterar-senha" replace state={{ from: destino }} />
  }
  return <Outlet />
}
