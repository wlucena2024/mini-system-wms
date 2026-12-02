import type { UsuarioLogado } from '../api/authTypes'
import { slugDaPagina } from './rotaUnidade'

/** Chave da sessao no storage do navegador. Removida ao sair ou expirar. */
export const CHAVE_SESSAO = 'aurax.auth'
export const EVENTO_SESSAO_EXPIRADA = 'aurax:sessao-expirada'

export interface Sessao {
  token: string
  /** Instante de expiracao (ISO-8601). */
  expiraEm: string
  usuario: UsuarioLogado
}

/** Le a sessao salva; descarta (e limpa) se estiver corrompida ou expirada. */
export function lerSessao(): Sessao | null {
  try {
    const bruto = window.localStorage.getItem(CHAVE_SESSAO)
    if (!bruto) {
      return null
    }
    const sessao = JSON.parse(bruto) as Sessao
    const expirada = new Date(sessao.expiraEm).getTime() <= Date.now()
    if (!sessao.token || !sessao.usuario || expirada) {
      limparSessao()
      return null
    }
    return sessao
  } catch {
    limparSessao()
    return null
  }
}

export function salvarSessao(sessao: Sessao): void {
  try {
    window.localStorage.setItem(CHAVE_SESSAO, JSON.stringify(sessao))
  } catch {
    // storage indisponivel (modo privado, cota); a sessao fica so em memoria
  }
}

export function limparSessao(): void {
  try {
    window.localStorage.removeItem(CHAVE_SESSAO)
  } catch {
    // ignora
  }
}

export function obterToken(): string | null {
  const sessao = lerSessao()
  if (slugDaPagina && sessao?.usuario.armazemSlug && sessao.usuario.armazemSlug !== slugDaPagina) return null
  return sessao?.token ?? null
}

/** Avisa a aplicacao que o backend recusou o token (expirado, usuario/armazem bloqueado). */
export function notificarSessaoExpirada(mensagem?: string): void {
  window.dispatchEvent(new CustomEvent(EVENTO_SESSAO_EXPIRADA, { detail: mensagem }))
}
