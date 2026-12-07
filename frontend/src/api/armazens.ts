import { del, get, post, put } from './client.ts'
import type { ArmazemRequest, ArmazemResponse, SenhaTemporariaResponse, StatusArmazem } from './authTypes.ts'

const BASE = '/admin/armazens'

export function listarArmazens(status?: StatusArmazem): Promise<ArmazemResponse[]> {
  return get<ArmazemResponse[]>(BASE, { status })
}

export function criarArmazem(body: ArmazemRequest): Promise<ArmazemResponse> {
  return post<ArmazemResponse>(BASE, body)
}

export function criarUnidadeDemo() {
  return post<{ unidade: ArmazemResponse; acesso: SenhaTemporariaResponse }>(`${BASE}/demonstracao`)
}

export function atualizarArmazem(id: number, body: ArmazemRequest): Promise<ArmazemResponse> {
  return put<ArmazemResponse>(`${BASE}/${id}`, body)
}

export function suspenderArmazem(id: number, motivo: string): Promise<ArmazemResponse> {
  return post<ArmazemResponse>(`${BASE}/${id}/suspender`, { motivo })
}

export function inativarArmazem(id: number, motivo: string): Promise<ArmazemResponse> {
  return post<ArmazemResponse>(`${BASE}/${id}/inativar`, { motivo })
}

export function reativarArmazem(id: number): Promise<ArmazemResponse> {
  return post<ArmazemResponse>(`${BASE}/${id}/reativar`)
}

export function redefinirSenhaSupervisor(id: number): Promise<SenhaTemporariaResponse> {
  return post<SenhaTemporariaResponse>(`${BASE}/${id}/redefinir-senha`)
}

export function excluirArmazem(id: number): Promise<void> {
  return del<void>(`${BASE}/${id}`)
}
