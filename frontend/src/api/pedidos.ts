import { get, post, postCsv } from './client'
import type {
  CadastroPedidoRequest,
  ImportarCsvResult,
  PedidoResponse,
  RelatorioPedidoResponse,
  TipoPedido,
} from './types'

const BASE = '/pedidos'

export interface ListarPedidosFiltro {
  tipo?: TipoPedido
  inicio?: string
  fim?: string
}

export function criarPedido(body: CadastroPedidoRequest): Promise<PedidoResponse> {
  return post<PedidoResponse>(BASE, body)
}

export function listarPedidos(filtro: ListarPedidosFiltro = {}): Promise<PedidoResponse[]> {
  return get<PedidoResponse[]>(BASE, {
    tipo: filtro.tipo,
    inicio: filtro.inicio,
    fim: filtro.fim,
  })
}

export function obterPedido(id: number): Promise<PedidoResponse> {
  return get<PedidoResponse>(`${BASE}/${id}`)
}

export function cancelarPedido(id: number): Promise<PedidoResponse> {
  return post<PedidoResponse>(`${BASE}/${id}/cancelar`)
}

export interface ImportarCsvParams {
  tipo: TipoPedido
  cliente?: string
  plataforma?: string
}

export function importarPedidosCsv(
  csvBody: string,
  params: ImportarCsvParams,
): Promise<ImportarCsvResult> {
  return postCsv<ImportarCsvResult>(`${BASE}/importar-csv`, csvBody, {
    tipo: params.tipo,
    cliente: params.cliente,
    plataforma: params.plataforma,
  })
}

export interface RelatorioPedidoFiltro {
  inicio?: string
  fim?: string
}

export function obterRelatorioPedidos(
  filtro: RelatorioPedidoFiltro = {},
): Promise<RelatorioPedidoResponse> {
  return get<RelatorioPedidoResponse>(`${BASE}/relatorio`, {
    inicio: filtro.inicio,
    fim: filtro.fim,
  })
}
