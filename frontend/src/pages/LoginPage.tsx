import { Navigate } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { LoginForm } from '../components/LoginForm'

export function LoginPage() {
  const { usuario } = useAuth()
  if (usuario) {
    return <Navigate to={usuario.perfil === 'MASTER' ? '/admin' : '/'} replace />
  }
  return (
    <LoginForm
      modo="armazem"
      titulo="PonteWMS"
      subtitulo="Acesse com o usuário do seu armazém ou loja."
      linkAlternativo={{ to: '/admin/login', texto: 'Sou o administrador geral' }}
    />
  )
}
