import { Navigate, useLocation } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { destinoOperacional } from '../auth/destinoOperacional'
import { ROTA_PORTAL_COLETOR } from '../auth/permissoesTelas'
import { LoginForm } from '../components/LoginForm'

export function ColetorLoginPage() {
  const { usuario } = useAuth()
  const location = useLocation()
  if (usuario) {
    const destino = usuario.perfil === 'MASTER' ? '/admin' : destinoOperacional(location.state, ROTA_PORTAL_COLETOR)
    return <Navigate to={destino} replace />
  }
  return (
    <LoginForm modo="armazem" titulo="Coletor PonteWMS"
        subtitulo="Entre com o usuário do seu armazém ou loja."
        destinoPadrao={ROTA_PORTAL_COLETOR}
        linkAlternativo={{ to: '/login', texto: 'Entrar no painel PonteWMS' }} />
  )
}
