import { useQueryClient } from '@tanstack/react-query'
import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react'
import type { ReactNode } from 'react'
import { useLocation } from 'react-router-dom'
import { consultarSessao } from '../api/auth'
import { slugDaPagina } from './rotaUnidade'
import type { LoginResponse, UsuarioLogado } from '../api/authTypes'
import {
  areaSessaoDoCaminho,
  chaveDaArea,
  EVENTO_SESSAO_EXPIRADA,
  lerSessao,
  limparSessao,
  salvarSessao,
} from './authStorage.ts'
import type { AreaSessao, Sessao, SessaoRecusada } from './authStorage.ts'

interface AuthContextValue {
  usuario: UsuarioLogado | null
  /** Mensagem mostrada na tela de login apos expirar/bloquear a sessao. */
  aviso: string | null
  entrar: (resposta: LoginResponse) => void
  sair: (mensagem?: string) => void
}

const AuthContext = createContext<AuthContextValue | null>(null)

// Maior atraso aceito por setTimeout (~24,8 dias).
const MAX_TIMEOUT_MS = 2_147_483_000

export function AuthProvider({ children }: { children: ReactNode }) {
  const { pathname } = useLocation()
  const inicioAdmin = pathname === '/' && !slugDaPagina && !lerSessao('armazem') && !!lerSessao('admin')
  const area = slugDaPagina ? 'armazem' : inicioAdmin ? 'admin' : areaSessaoDoCaminho(pathname)
  return <SessaoProvider key={area} area={area}>{children}</SessaoProvider>
}

function SessaoProvider({ area, children }: { area: AreaSessao; children: ReactNode }) {
  const queryClient = useQueryClient()
  const [sessao, setSessao] = useState<Sessao | null>(() => lerSessao(area))
  const [aviso, setAviso] = useState<string | null>(null)

  const entrar = useCallback((resposta: LoginResponse) => {
    const nova: Sessao = {
      token: resposta.token,
      expiraEm: resposta.expiraEm,
      usuario: resposta.usuario,
    }
    queryClient.clear()
    salvarSessao(nova)
    setSessao(nova)
    setAviso(null)
  }, [queryClient])

  // Sair: limpa o storage, o cache de dados e o estado em memoria.
  const sair = useCallback(
    (mensagem?: string) => {
      limparSessao(area)
      queryClient.clear()
      setSessao(null)
      setAviso(mensagem ?? null)
    },
    [area, queryClient],
  )

  // O backend recusou o token (401): encerra a sessao com a mensagem recebida.
  useEffect(() => {
    function aoExpirar(evento: Event) {
      const detalhe = (evento as CustomEvent<SessaoRecusada>).detail
      if (detalhe?.area === area && lerSessao(area)?.token === detalhe.token) sair(detalhe.mensagem)
    }
    window.addEventListener(EVENTO_SESSAO_EXPIRADA, aoExpirar)
    return () => window.removeEventListener(EVENTO_SESSAO_EXPIRADA, aoExpirar)
  }, [area, sair])

  // Expiracao local do token.
  useEffect(() => {
    if (!sessao) {
      return
    }
    const restante = new Date(sessao.expiraEm).getTime() - Date.now()
    if (restante <= 0) {
      sair('Sua sessão expirou. Entre novamente.')
      return
    }
    const timer = window.setTimeout(
      () => sair('Sua sessão expirou. Entre novamente.'),
      Math.min(restante, MAX_TIMEOUT_MS),
    )
    return () => window.clearTimeout(timer)
  }, [sessao, sair])

  // Sincroniza logout/login entre abas.
  useEffect(() => {
    function aoMudarStorage(evento: StorageEvent) {
      if (!chaveDaArea(evento.key, area)) return
      const atual = lerSessao(area)
      if (atual?.token !== sessao?.token) queryClient.clear()
      setSessao(atual)
    }
    window.addEventListener('storage', aoMudarStorage)
    return () => window.removeEventListener('storage', aoMudarStorage)
  }, [area, queryClient, sessao?.token])

  useEffect(() => {
    if (!sessao || sessao.usuario.perfil === 'MASTER' || sessao.usuario.armazemSlug) return
    let ativa = true
    void consultarSessao().then((usuario) => {
      if (!ativa || lerSessao(area)?.token !== sessao.token) return
      const atualizada = { ...sessao, usuario }
      salvarSessao(atualizada)
      setSessao(atualizada)
    }).catch(() => { /* O login continua disponível se a sessão antiga não puder ser atualizada. */ })
    return () => { ativa = false }
  }, [area, sessao])

  const usuario = sessao?.usuario ?? null
  const usuarioDaPagina = slugDaPagina && usuario?.armazemSlug !== slugDaPagina ? null : usuario
  const valor = useMemo<AuthContextValue>(
    () => ({ usuario: usuarioDaPagina, aviso, entrar, sair }),
    [usuarioDaPagina, aviso, entrar, sair],
  )

  return <AuthContext.Provider value={valor}>{children}</AuthContext.Provider>
}

export function useAuth(): AuthContextValue {
  const contexto = useContext(AuthContext)
  if (!contexto) {
    throw new Error('useAuth deve ser usado dentro de <AuthProvider>.')
  }
  return contexto
}
