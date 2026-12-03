import { del, get, post, put } from './client'
import type { CadastroProdutoRequest, ProdutoResponse } from './types'

import type { PaginaConsulta } from './paginacao'

const BASE = '/produtos'

export function reativarProduto(id: number): Promise<ProdutoResponse> {
  return post<ProdutoResponse>(`${BASE}/${id}/reativar`)
}

export function listarProdutos(ativo?: boolean): Promise<ProdutoResponse[]> {
  return get<ProdutoResponse[]>(BASE, ativo === undefined ? undefined : { ativo })
}

export function listarPaginaProdutos(ativo: boolean | undefined, pagina: number, busca: string) {
  return get<PaginaConsulta<ProdutoResponse>>(BASE + '/paginados', { ativo, pagina, busca: busca || undefined })
}

export function obterProduto(id: number): Promise<ProdutoResponse> {
  return get<ProdutoResponse>(`${BASE}/${id}`)
}

export function criarProduto(body: CadastroProdutoRequest): Promise<ProdutoResponse> {
  return post<ProdutoResponse>(BASE, body)
}

export function atualizarProduto(
  id: number,
  body: CadastroProdutoRequest,
): Promise<ProdutoResponse> {
  return put<ProdutoResponse>(`${BASE}/${id}`, body)
}

export function excluirProduto(id: number): Promise<void> {
  return del<void>(`${BASE}/${id}`)
}
