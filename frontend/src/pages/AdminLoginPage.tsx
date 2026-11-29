import { Navigate } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { LoginForm } from '../components/LoginForm'

export function AdminLoginPage() {
  const { usuario } = useAuth()
  if (usuario) {
    return <Navigate to={usuario.perfil === 'MASTER' ? '/admin' : '/'} replace />
  }
  return (
    <LoginForm
      modo="admin"
      titulo="Administração geral"
      subtitulo="Acesso restrito ao administrador do PonteWMS."
      linkAlternativo={{ to: '/login', texto: 'Voltar ao login de armazém/loja' }}
    />
  )
}
