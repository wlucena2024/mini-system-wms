import { LogIn, Warehouse } from 'lucide-react'
import { useState } from 'react'
import type { FormEvent } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { loginAdmin, loginArmazem } from '../api/auth'
import { ApiError } from '../api/client'
import type { LoginResponse } from '../api/authTypes'
import { useAuth } from '../auth/AuthContext'
import { slugDaPagina, urlDaUnidade } from '../auth/rotaUnidade'
import { destinoOperacional } from '../auth/destinoOperacional'
import { Button } from './Button'
import { MasterMfaForm } from './MasterMfaForm'

interface LoginFormProps {
  titulo: string
  subtitulo: string
  /** admin = login do administrador geral; armazem = supervisor/operador. */
  modo: 'admin' | 'armazem'
  linkAlternativo: { to: string; texto: string }
  destinoPadrao?: string
  voltarParaInicio?: boolean
}

/** Cartao de login compartilhado pelas duas telas (armazem/loja e administrador geral). */
export function LoginForm({ titulo, subtitulo, modo, linkAlternativo, destinoPadrao, voltarParaInicio }: LoginFormProps) {
  const { entrar, aviso } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const [login, setLogin] = useState('')
  const [senha, setSenha] = useState('')
  const [erro, setErro] = useState<string | null>(null)
  const [enviando, setEnviando] = useState(false)
  const [desafio, setDesafio] = useState<LoginResponse | null>(null)

  function destinoAposLogin(): string {
    if (modo === 'admin') {
      const origem = (location.state as { from?: string } | null)?.from
      return typeof origem === 'string' && origem.startsWith('/admin') && origem !== '/admin/login'
        ? origem : '/admin'
    }
    return destinoOperacional(location.state, destinoPadrao)
  }

  async function handleSubmit(evento: FormEvent) {
    evento.preventDefault()
    if (!login.trim() || !senha) {
      setErro('Informe o login e a senha.')
      return
    }
    setEnviando(true)
    setErro(null)
    try {
      const resposta = await (modo === 'admin' ? loginAdmin : loginArmazem)({
        login: login.trim(),
        senha,
      })
      if (resposta.mfaPendente) {
        setSenha('')
        setDesafio(resposta)
        return
      }
      entrar(resposta)
      const destino = destinoAposLogin()
      if (modo === 'armazem' && !slugDaPagina && resposta.usuario.armazemSlug) {
        window.location.replace(urlDaUnidade(resposta.usuario.armazemSlug, destino))
        return
      }
      if (resposta.usuario.trocaSenhaObrigatoria) {
        navigate('/alterar-senha', { replace: true, state: { from: destino } })
      } else {
        navigate(destino, { replace: true })
      }
    } catch (err) {
      setErro(err instanceof ApiError ? err.message : 'Não foi possível entrar. Tente novamente.')
    } finally {
      setEnviando(false)
    }
  }

  if (desafio) {
    return <MasterMfaForm desafio={desafio} onCancel={() => setDesafio(null)} onSuccess={(sessao) => {
      entrar(sessao)
      navigate(destinoAposLogin(), { replace: true })
    }} />
  }

  return (
    <main className={modo === 'admin' ? 'auth-page auth-page--admin' : 'auth-page'}>
      <section className="auth-card" aria-labelledby="auth-titulo">
        <span className="brand-mark auth-card__logo" aria-hidden="true"><Warehouse size={28} /></span>
        <h1 className="auth-card__title" id="auth-titulo">
          {titulo}
        </h1>
        <p className="auth-card__subtitle">{subtitulo}</p>

        {aviso && !erro && (
          <p className="auth-alert auth-alert--warning" role="status">
            {aviso}
          </p>
        )}
        {erro && (
          <p className="auth-alert auth-alert--danger" role="alert">
            {erro}
          </p>
        )}

        <form className="form" onSubmit={handleSubmit} noValidate>
          <div className="field">
            <label className="field__label" htmlFor="login-usuario">
              Login
            </label>
            <input
              id="login-usuario"
              className="field__input"
              type="text"
              autoComplete="username"
              autoFocus
              value={login}
              onChange={(e) => setLogin(e.target.value)}
            />
          </div>
          <div className="field">
            <label className="field__label" htmlFor="login-senha">
              Senha
            </label>
            <input
              id="login-senha"
              className="field__input"
              type="password"
              autoComplete="current-password"
              value={senha}
              onChange={(e) => setSenha(e.target.value)}
            />
          </div>
          <Button type="submit" loading={enviando} iconLeft={<LogIn size={16} aria-hidden="true" />}>
            Entrar
          </Button>
        </form>

        {slugDaPagina && linkAlternativo.to === '/admin/login'
          ? <a className="auth-link" href={linkAlternativo.to}>{linkAlternativo.texto}</a>
          : <Link className="auth-link" to={linkAlternativo.to}>{linkAlternativo.texto}</Link>}
        {voltarParaInicio && <Link className="auth-link" to="/">Voltar ao início</Link>}
      </section>
    </main>
  )
}
