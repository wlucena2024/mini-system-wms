import { get, post, put } from './client'
import type { LoginRequest } from './authTypes'
import type { CadastroExpedicaoRequest, EdicaoExpedicaoRequest, ExpedicaoResponse, FaturamentoRequest } from './types'

const BASE = '/expedicoes'

export function listarExpedicoes(): Promise<ExpedicaoResponse[]> {
  return get<ExpedicaoResponse[]>(BASE)
}

export function obterExpedicao(id: number): Promise<ExpedicaoResponse> {
  return get<ExpedicaoResponse>(`${BASE}/${id}`)
}

export function criarExpedicao(
  body: CadastroExpedicaoRequest,
): Promise<ExpedicaoResponse> {
  return post<ExpedicaoResponse>(BASE, body)
}

export function expedir(id: number): Promise<ExpedicaoResponse> {
  return post<ExpedicaoResponse>(`${BASE}/${id}/expedir`)
}

export function faturarExpedicao(id: number, nota: FaturamentoRequest) {
  return post<ExpedicaoResponse>(BASE + '/' + id + '/faturamento', nota)
}

export function cancelarExpedicao(id: number): Promise<ExpedicaoResponse> {
  return post<ExpedicaoResponse>(`${BASE}/${id}/cancelar`)
}

export function editarExpedicao(id: number, body: EdicaoExpedicaoRequest) {
  return put<ExpedicaoResponse>(`${BASE}/${id}`, body)
}

export function reabrirExpedicao(id: number, credenciais: LoginRequest) {
  return post<ExpedicaoResponse>(`${BASE}/${id}/reabrir`, credenciais)
}
