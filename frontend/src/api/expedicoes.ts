import { get, post } from './client'
import type { CadastroExpedicaoRequest, ExpedicaoResponse } from './types'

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

export function cancelarExpedicao(id: number): Promise<ExpedicaoResponse> {
  return post<ExpedicaoResponse>(`${BASE}/${id}/cancelar`)
}
