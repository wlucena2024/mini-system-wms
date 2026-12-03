import { Navigate, useLocation } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { destinoOperacional } from '../auth/destinoOperacional'
import { LoginForm } from '../components/LoginForm'

export function LoginPage() {
  const { usuario } = useAuth()
  const { state } = useLocation()
  if (usuario) {
    return <Navigate to={usuario.perfil === 'MASTER' ? '/admin' : destinoOperacional(state)} replace />
  }
  return (
    <LoginForm
      modo="armazem"
      titulo="PonteWMS"
      subtitulo="Acesse com o usuário do seu armazém ou loja."
      voltarParaInicio
      linkAlternativo={{ to: '/admin/login', texto: 'Sou o administrador geral' }}
    />
  )
}
