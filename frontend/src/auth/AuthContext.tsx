import { useQueryClient } from '@tanstack/react-query'
import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react'
import type { ReactNode } from 'react'
import type { LoginResponse, UsuarioLogado } from '../api/authTypes'
import {
  CHAVE_SESSAO,
  EVENTO_SESSAO_EXPIRADA,
  lerSessao,
  limparSessao,
  salvarSessao,
} from './authStorage.ts'
import type { Sessao } from './authStorage.ts'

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
  const queryClient = useQueryClient()
  const [sessao, setSessao] = useState<Sessao | null>(() => lerSessao())
  const [aviso, setAviso] = useState<string | null>(null)

  const entrar = useCallback((resposta: LoginResponse) => {
    const nova: Sessao = {
      token: resposta.token,
      expiraEm: resposta.expiraEm,
      usuario: resposta.usuario,
    }
    salvarSessao(nova)
    setSessao(nova)
    setAviso(null)
  }, [])

  // Sair: limpa o storage, o cache de dados e o estado em memoria.
  const sair = useCallback(
    (mensagem?: string) => {
      limparSessao()
      queryClient.clear()
      setSessao(null)
      setAviso(mensagem ?? null)
    },
    [queryClient],
  )

  // O backend recusou o token (401): encerra a sessao com a mensagem recebida.
  useEffect(() => {
    function aoExpirar(evento: Event) {
      const detalhe = (evento as CustomEvent<string | undefined>).detail
      sair(detalhe ?? 'Sua sessão expirou. Entre novamente.')
    }
    window.addEventListener(EVENTO_SESSAO_EXPIRADA, aoExpirar)
    return () => window.removeEventListener(EVENTO_SESSAO_EXPIRADA, aoExpirar)
  }, [sair])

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
      if (evento.key === CHAVE_SESSAO) {
        queryClient.clear()
        setSessao(lerSessao())
      }
    }
    window.addEventListener('storage', aoMudarStorage)
    return () => window.removeEventListener('storage', aoMudarStorage)
  }, [queryClient])

  const valor = useMemo<AuthContextValue>(
    () => ({ usuario: sessao?.usuario ?? null, aviso, entrar, sair }),
    [sessao, aviso, entrar, sair],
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
