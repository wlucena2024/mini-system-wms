import { get, post, put } from './client'
import type { LoginRequest } from './authTypes'
import type { CadastroRecebimentoRequest, RecebimentoResponse } from './types'

const BASE = '/recebimentos'

export function listarRecebimentos(): Promise<RecebimentoResponse[]> {
  return get<RecebimentoResponse[]>(BASE)
}

export function obterRecebimento(id: number): Promise<RecebimentoResponse> {
  return get<RecebimentoResponse>(`${BASE}/${id}`)
}

export function criarRecebimento(
  body: CadastroRecebimentoRequest,
): Promise<RecebimentoResponse> {
  return post<RecebimentoResponse>(BASE, body)
}

export function confirmarRecebimento(id: number): Promise<RecebimentoResponse> {
  return post<RecebimentoResponse>(`${BASE}/${id}/confirmar`)
}

export function cancelarRecebimento(id: number): Promise<RecebimentoResponse> {
  return post<RecebimentoResponse>(`${BASE}/${id}/cancelar`)
}

export function editarRecebimento(id: number, body: CadastroRecebimentoRequest) {
  return put<RecebimentoResponse>(`${BASE}/${id}`, body)
}

export function reabrirRecebimento(id: number, credenciais: LoginRequest) {
  return post<RecebimentoResponse>(`${BASE}/${id}/reabrir`, credenciais)
}
