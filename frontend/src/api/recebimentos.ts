import { get, post } from './client'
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
