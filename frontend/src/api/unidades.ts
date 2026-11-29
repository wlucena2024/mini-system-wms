import { del, get, post, put } from './client'
import type { CadastroUnidadeRequest, UnidadeResponse } from './types'

const BASE = '/unidades'

export function listarUnidades(): Promise<UnidadeResponse[]> {
  return get<UnidadeResponse[]>(BASE)
}

export function obterUnidade(id: number): Promise<UnidadeResponse> {
  return get<UnidadeResponse>(`${BASE}/${id}`)
}

export function criarUnidade(body: CadastroUnidadeRequest): Promise<UnidadeResponse> {
  return post<UnidadeResponse>(BASE, body)
}

export function atualizarUnidade(
  id: number,
  body: CadastroUnidadeRequest,
): Promise<UnidadeResponse> {
  return put<UnidadeResponse>(`${BASE}/${id}`, body)
}

export function excluirUnidade(id: number): Promise<void> {
  return del<void>(`${BASE}/${id}`)
}
