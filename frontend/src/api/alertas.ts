import { get, post } from './client'
import type { AlertaResponse, ProdutoBaixoEstoqueResponse } from './types'

const BASE = '/alertas'

export function listarAlertas(): Promise<AlertaResponse[]> {
  return get<AlertaResponse[]>(BASE)
}

export function marcarAlertaLido(id: number): Promise<AlertaResponse> {
  return post<AlertaResponse>(`${BASE}/${id}/marcar-lido`)
}

export function listarProdutosBaixoEstoque(): Promise<ProdutoBaixoEstoqueResponse[]> {
  return get<ProdutoBaixoEstoqueResponse[]>(`${BASE}/produtos-baixo-estoque`)
}
