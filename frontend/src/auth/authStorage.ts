import type { UsuarioLogado } from '../api/authTypes'
import { slugDaPagina } from './rotaUnidade'

const CHAVE_LEGADA = 'aurax.auth'
export type AreaSessao = 'admin' | 'armazem'
const CHAVES_SESSAO = { admin: 'aurax.auth.admin', armazem: 'aurax.auth.armazem' } as const
export const EVENTO_SESSAO_EXPIRADA = 'aurax:sessao-expirada'

export interface Sessao {
  token: string
  /** Instante de expiracao (ISO-8601). */
  expiraEm: string
  usuario: UsuarioLogado
}

export interface SessaoRecusada {
  area: AreaSessao
  token: string
  mensagem: string
}

const sessoesEmMemoria: Partial<Record<AreaSessao, Sessao>> = {}

export function areaSessaoDoCaminho(caminho: string): AreaSessao {
  return /^\/(?:auth\/)?admin(?:\/|$)/i.test(caminho) ? 'admin' : 'armazem'
}

function areaDaSessao(sessao: Sessao): AreaSessao {
  return sessao.usuario.perfil === 'MASTER' ? 'admin' : 'armazem'
}

function ativa(sessao: Sessao): boolean {
  return !!sessao.token && !!sessao.usuario && new Date(sessao.expiraEm).getTime() > Date.now()
}

function lerChave(chave: string): Sessao | null {
  try {
    const bruto = window.localStorage.getItem(chave)
    if (!bruto) {
      return null
    }
    const sessao = JSON.parse(bruto) as Sessao
    if (sessao && ativa(sessao)) return sessao
  } catch {
    // Pode estar corrompida ou o navegador pode ter bloqueado o armazenamento.
  }
  removerChave(chave)
  return null
}

export function lerSessao(area: AreaSessao): Sessao | null {
  const emMemoria = sessoesEmMemoria[area]
  if (emMemoria && ativa(emMemoria)) return emMemoria
  if (emMemoria) delete sessoesEmMemoria[area]
  const armazenada = lerChave(CHAVES_SESSAO[area]) ?? lerChave(CHAVE_LEGADA)
  return armazenada && areaDaSessao(armazenada) === area ? armazenada : null
}

export function chaveDaArea(chave: string | null, area: AreaSessao): boolean {
  return chave === null || chave === CHAVES_SESSAO[area] || chave === CHAVE_LEGADA
}

function removerChave(chave: string): void {
  try {
    window.localStorage.removeItem(chave)
  } catch {
    // O navegador pode bloquear o armazenamento.
  }
}

export function salvarSessao(sessao: Sessao): void {
  const area = areaDaSessao(sessao)
  delete sessoesEmMemoria[area]
  try {
    window.localStorage.setItem(CHAVES_SESSAO[area], JSON.stringify(sessao))
    limparLegadoDaArea(area)
  } catch {
    sessoesEmMemoria[area] = sessao
  }
}

function limparLegadoDaArea(area: AreaSessao): void {
  const legado = lerChave(CHAVE_LEGADA)
  if (legado && areaDaSessao(legado) === area) removerChave(CHAVE_LEGADA)
}

export function limparSessao(area: AreaSessao): void {
  delete sessoesEmMemoria[area]
  removerChave(CHAVES_SESSAO[area])
  limparLegadoDaArea(area)
}

export function obterToken(area: AreaSessao): string | null {
  const sessao = lerSessao(area)
  if (area === 'armazem' && slugDaPagina && sessao?.usuario.armazemSlug && sessao.usuario.armazemSlug !== slugDaPagina) return null
  return sessao?.token ?? null
}

/** Avisa a aplicacao que o backend recusou o token (expirado, usuario/armazem bloqueado). */
export function notificarSessaoExpirada(detalhe: SessaoRecusada): void {
  window.dispatchEvent(new CustomEvent(EVENTO_SESSAO_EXPIRADA, { detail: detalhe }))
}
