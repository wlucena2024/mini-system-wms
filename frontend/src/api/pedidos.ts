import { get, post, postCsv } from './client'
import type {
  CadastroPedidoRequest,
  ImportarCsvResult,
  PedidoResponse,
  RelatorioPedidoResponse,
  StatusPedido,
  TipoPedido,
} from './types'

const BASE = '/pedidos'

export interface ListarPedidosFiltro {
  tipo?: TipoPedido
  status?: StatusPedido
  inicio?: string
  fim?: string
}

export function criarPedido(body: CadastroPedidoRequest): Promise<PedidoResponse> {
  return post<PedidoResponse>(BASE, body)
}

export function listarPedidos(filtro: ListarPedidosFiltro = {}): Promise<PedidoResponse[]> {
  return get<PedidoResponse[]>(BASE, {
    tipo: filtro.tipo,
    status: filtro.status,
    inicio: filtro.inicio,
    fim: filtro.fim,
  })
}

export function listarReservas(filtro: ListarPedidosFiltro): Promise<PedidoResponse[]> {
  return get<PedidoResponse[]>(`${BASE}/reservas`, { tipo: filtro.tipo, inicio: filtro.inicio, fim: filtro.fim })
}

export function obterPedido(id: number): Promise<PedidoResponse> {
  return get<PedidoResponse>(`${BASE}/${id}`)
}

export function cancelarPedido(id: number, somenteReserva = false): Promise<PedidoResponse> {
  return post<PedidoResponse>(`${BASE}${somenteReserva ? '/reservas' : ''}/${id}/cancelar`)
}

export interface ImportarCsvParams {
  canalOperacional?: CadastroPedidoRequest["canalOperacional"]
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
    canalOperacional: params.canalOperacional,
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
