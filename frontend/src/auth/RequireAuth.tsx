import { Navigate, Outlet, useLocation } from 'react-router-dom'
import { useAuth } from './AuthContext.tsx'

interface RequireAuthProps {
  /** admin = area do administrador geral; armazem = area operacional. */
  area: 'admin' | 'armazem'
}

/** Protege rotas: sem login volta ao login da area; perfil na area errada e redirecionado. */
export function RequireAuth({ area }: RequireAuthProps) {
  const { usuario } = useAuth()
  const location = useLocation()

  if (!usuario) {
    return (
      <Navigate
        to={area === 'admin' ? '/admin/login' : '/login'}
        replace
        state={{ from: location.pathname }}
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
    return <Navigate to="/alterar-senha" replace />
  }
  return <Outlet />
}
