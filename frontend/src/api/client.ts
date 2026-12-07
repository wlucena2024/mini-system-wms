import { areaSessaoDoCaminho, notificarSessaoExpirada, obterToken } from '../auth/authStorage.ts'
import type { SessaoRecusada } from '../auth/authStorage.ts'
import { slugDaPagina } from '../auth/rotaUnidade'
import type { ErrorResponse, Violation } from './types'

const BASE_URL =
  (import.meta.env.VITE_API_BASE_URL as string | undefined)
  || (import.meta.env.DEV ? 'http://localhost:8080' : window.location.origin)

const API_PREFIX = '/api'

export type QueryParams = Record<
  string,
  string | number | boolean | null | undefined
>

/**
 * Erro lançado quando o backend responde com status >= 400.
 * Carrega o status HTTP, a mensagem e, quando houver (422), as violations de validação.
 */
export class ApiError extends Error {
  readonly status: number
  readonly violations: Violation[]
  readonly body: ErrorResponse | null

  constructor(status: number, message: string, body: ErrorResponse | null) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.violations = body?.violations ?? []
    this.body = body
  }

  /** Retorna a mensagem da primeira violation de um campo, se existir. */
  violationOf(field: string): string | undefined {
    return this.violations.find((v) => v.field === field)?.message
  }
}

export function buildUrl(path: string, params?: QueryParams): string {
  const normalized = path.startsWith('/') ? path : `/${path}`
  const global = areaSessaoDoCaminho(normalized) === 'admin'
  const prefixo = slugDaPagina && !global ? API_PREFIX + '/' + slugDaPagina : API_PREFIX
  const rota = slugDaPagina && normalized.startsWith('/integracao/v1')
    ? normalized.replace('/integracao/v1', '/integracoes/v1') : normalized
  const url = new URL(prefixo + rota, BASE_URL)
  if (params) {
    for (const [key, value] of Object.entries(params)) {
      if (value !== null && value !== undefined && value !== '') {
        url.searchParams.set(key, String(value))
      }
    }
  }
  return url.toString()
}

type TokenEnviado = Omit<SessaoRecusada, 'mensagem'>

async function parseError(response: Response, sessao?: TokenEnviado): Promise<never> {
  let body: ErrorResponse | null = null
  let message = `Erro ${response.status}`
  try {
    const text = await response.text()
    if (text) {
      body = JSON.parse(text) as ErrorResponse
      if (body?.message) {
        message = body.message
      }
    }
  } catch {
    // corpo não-JSON ou vazio; mantém mensagem padrão
  }
  // Token invalido/expirado ou armazem suspenso: encerra a sessao no frontend.
  if (response.status === 401 && sessao) {
    notificarSessaoExpirada({ ...sessao, mensagem: message })
  }
  throw new ApiError(response.status, message, body)
}

async function handle<T>(response: Response, sessao?: TokenEnviado): Promise<T> {
  if (!response.ok) {
    await parseError(response, sessao)
  }
  // 204 No Content ou corpo vazio
  if (response.status === 204) {
    return undefined as T
  }
  const text = await response.text()
  if (!text) {
    return undefined as T
  }
  return JSON.parse(text) as T
}

interface RequestOptions {
  params?: QueryParams
  body?: unknown
  tokenExplicito?: string
  idempotente?: boolean
  chaveOperacao?: string
  signal?: AbortSignal
}

const operacoesSemResposta = new Map<string, { chave: string; expira: number }>()

async function enviar<T>(url: string, init: RequestInit, idempotente: boolean, sessao?: TokenEnviado): Promise<T> {
  if (!idempotente) return handle<T>(await fetch(url, init), sessao)
  const headers = new Headers(init.headers)
  const operacao = JSON.stringify([headers.get('Authorization'), url, init.body])
  const anterior = operacoesSemResposta.get(operacao)
  const chave = anterior && anterior.expira > Date.now() ? anterior.chave : crypto.randomUUID()
  headers.set('Idempotency-Key', chave)
  try {
    const resultado = await handle<T>(await fetch(url, { ...init, headers }), sessao)
    operacoesSemResposta.delete(operacao)
    return resultado
  } catch (erro) {
    if (erro instanceof ApiError && erro.status < 500) {
      operacoesSemResposta.delete(operacao)
    } else {
      lembrarEnvio(operacao, chave)
    }
    throw erro
  }
}

function lembrarEnvio(operacao: string, chave: string) {
  if (operacoesSemResposta.size >= 30) {
    const primeira = operacoesSemResposta.keys().next().value
    if (primeira !== undefined) operacoesSemResposta.delete(primeira)
  }
  operacoesSemResposta.set(operacao, { chave, expira: Date.now() + 10 * 60 * 1000 })
}

async function request<T>(
  method: string,
  path: string,
  options: RequestOptions = {},
): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' }
  const area = areaSessaoDoCaminho(path)
  const token = options.tokenExplicito ?? obterToken(area)
  if (token) {
    headers.Authorization = `Bearer ${token}`
  }
  const init: RequestInit = { method, headers, signal: options.signal }
  if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json'
    init.body = JSON.stringify(options.body)
  }
  if (options.chaveOperacao) headers['Idempotency-Key'] = options.chaveOperacao
  // Falha de login (401) e erro de credenciais, nao sessao expirada.
  const ehLogin = path === '/auth/login' || path === '/auth/admin/login'
  const sessao = token && !ehLogin && options.tokenExplicito === undefined ? { area, token } : undefined
  return enviar<T>(buildUrl(path, options.params), init, options.idempotente === true, sessao)
}

export function get<T>(path: string, params?: QueryParams): Promise<T> {
  return request<T>('GET', path, { params })
}

export function getComToken<T>(path: string, tokenExplicito: string, params?: QueryParams): Promise<T> {
  return request<T>('GET', path, { tokenExplicito, params })
}

export function postIdempotenteComToken<T>(path: string, tokenExplicito: string, body: unknown): Promise<T> {
  return request<T>('POST', path, { tokenExplicito, body, idempotente: true })
}

export async function baixarComprovante(path: string, tokenExplicito?: string) {
  const token = tokenExplicito ?? obterToken(areaSessaoDoCaminho(path))
  const resposta = await fetch(buildUrl(path), {
    cache: 'no-store', headers: token ? { Authorization: `Bearer ${token}` } : {},
  })
  if (!resposta.ok) throw new Error('O comprovante não está disponível para este acesso.')
  const arquivo = await resposta.blob()
  const extensao = arquivo.type === 'image/png' ? 'png' : arquivo.type === 'image/jpeg' ? 'jpg' : 'pdf'
  const url = URL.createObjectURL(arquivo)
  const link = document.createElement('a')
  link.href = url
  link.download = `comprovante-entrega.${extensao}`
  link.click()
  window.setTimeout(() => URL.revokeObjectURL(url), 1000)
}

export function post<T>(path: string, body?: unknown, params?: QueryParams): Promise<T> {
  return request<T>('POST', path, { body, params })
}

export function postIdempotente<T>(path: string, body: unknown, chaveOperacao?: string, signal?: AbortSignal): Promise<T> {
  return request<T>('POST', path, { body, idempotente: chaveOperacao === undefined, chaveOperacao, signal })
}

export function postComToken<T>(path: string, tokenExplicito: string, body?: unknown): Promise<T> {
  return request<T>('POST', path, { tokenExplicito, body })
}

export function put<T>(path: string, body?: unknown, params?: QueryParams): Promise<T> {
  return request<T>('PUT', path, { body, params })
}

export function del<T>(path: string, params?: QueryParams): Promise<T> {
  return request<T>('DELETE', path, { params })
}

/**
 * Envio de CSV cru (Content-Type: text/csv) com query params.
 * Usado pela importação de pedidos.
 */
export async function postCsv<T>(
  path: string,
  csvBody: string,
  params?: QueryParams,
): Promise<T> {
  const headers: Record<string, string> = {
    Accept: 'application/json',
    'Content-Type': 'text/csv',
  }
  const area = areaSessaoDoCaminho(path)
  const token = obterToken(area)
  if (token) {
    headers.Authorization = `Bearer ${token}`
  }
  return enviar<T>(buildUrl(path, params), {
    method: 'POST',
    headers,
    body: csvBody,
  }, true, token ? { area, token } : undefined)
}
