import { KeyRound } from 'lucide-react'
import { useState } from 'react'
import type { FormEvent } from 'react'
import { Navigate, useLocation, useNavigate } from 'react-router-dom'
import { alterarSenhaObrigatoria } from '../api/auth'
import { ApiError } from '../api/client'
import { useAuth } from '../auth/AuthContext'
import { destinoOperacional } from '../auth/destinoOperacional'
import { ROTA_LOGIN_COLETOR, ROTA_PORTAL_COLETOR } from '../auth/permissoesTelas'
import { Button } from '../components/Button'

export function AlterarSenhaPage() {
  const { usuario, entrar, sair } = useAuth()
  const location = useLocation()
  const navigate = useNavigate()
  const [senha, setSenha] = useState('')
  const [confirmacao, setConfirmacao] = useState('')
  const [erro, setErro] = useState<string | null>(null)
  const [enviando, setEnviando] = useState(false)

  const destino = destinoOperacional(location.state)
  if (!usuario?.trocaSenhaObrigatoria) return <Navigate to={destino} replace />

  function voltarAoLogin() {
    const vemDoColetor = destino === ROTA_PORTAL_COLETOR || destino.startsWith(ROTA_PORTAL_COLETOR + '/')
      || destino.startsWith(ROTA_PORTAL_COLETOR + '?')
    sair()
    navigate(vemDoColetor ? ROTA_LOGIN_COLETOR : '/login', { replace: true, state: { from: destino } })
  }

  async function salvar(evento: FormEvent) {
    evento.preventDefault()
    if (senha !== confirmacao) {
      setErro('As duas senhas precisam ser iguais.')
      return
    }
    setErro(null)
    setEnviando(true)
    try {
      entrar(await alterarSenhaObrigatoria(senha))
    } catch (falha) {
      setErro(falha instanceof ApiError ? falha.violationOf('novaSenha') ?? falha.message : 'Não foi possível alterar a senha.')
    } finally {
      setEnviando(false)
    }
  }

  return (
    <main className="auth-page">
      <section className="auth-card" aria-labelledby="troca-senha-titulo">
        <span className="brand-mark auth-card__logo" aria-hidden="true"><KeyRound size={24} /></span>
        <h1 className="auth-card__title" id="troca-senha-titulo">Defina uma nova senha</h1>
        <p className="auth-card__subtitle">Para acessar o PonteWMS, substitua a senha temporária. Use pelo menos 8 caracteres.</p>
        {erro && <p className="auth-alert auth-alert--danger" role="alert">{erro}</p>}
        <form className="form" onSubmit={salvar}>
          <div className="field">
            <label className="field__label" htmlFor="nova-senha">Nova senha</label>
            <input id="nova-senha" className="field__input" type="password" autoComplete="new-password"
              minLength={8} maxLength={72} required autoFocus value={senha} onChange={(e) => setSenha(e.target.value)} />
          </div>
          <div className="field">
            <label className="field__label" htmlFor="confirmar-senha">Confirme a nova senha</label>
            <input id="confirmar-senha" className="field__input" type="password" autoComplete="new-password"
              minLength={8} maxLength={72} required value={confirmacao} onChange={(e) => setConfirmacao(e.target.value)} />
          </div>
          <Button type="submit" loading={enviando}>Salvar senha e entrar</Button>
        </form>
        <Button variant="ghost" disabled={enviando} onClick={voltarAoLogin}>Voltar ao login</Button>
      </section>
    </main>
  )
}
