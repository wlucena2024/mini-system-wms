import { get, put } from './client'
import type {
  EstrategiaEstoqueDto,
  EstrategiaExpedicaoDto,
  EstrategiaPedidoDto,
  EstrategiaRecebimentoDto,
} from './types'

const BASE = '/estrategias'

export function obterEstrategiaEstoque(): Promise<EstrategiaEstoqueDto> {
  return get<EstrategiaEstoqueDto>(`${BASE}/estoque`)
}

export function atualizarEstrategiaEstoque(
  body: EstrategiaEstoqueDto,
): Promise<EstrategiaEstoqueDto> {
  return put<EstrategiaEstoqueDto>(`${BASE}/estoque`, body)
}

export function obterEstrategiaPedido(): Promise<EstrategiaPedidoDto> {
  return get<EstrategiaPedidoDto>(`${BASE}/pedido`)
}

export function atualizarEstrategiaPedido(
  body: EstrategiaPedidoDto,
): Promise<EstrategiaPedidoDto> {
  return put<EstrategiaPedidoDto>(`${BASE}/pedido`, body)
}

export function obterEstrategiaRecebimento(): Promise<EstrategiaRecebimentoDto> {
  return get<EstrategiaRecebimentoDto>(`${BASE}/recebimento`)
}

export function atualizarEstrategiaRecebimento(
  body: EstrategiaRecebimentoDto,
): Promise<EstrategiaRecebimentoDto> {
  return put<EstrategiaRecebimentoDto>(`${BASE}/recebimento`, body)
}

export function obterEstrategiaExpedicao(): Promise<EstrategiaExpedicaoDto> {
  return get<EstrategiaExpedicaoDto>(`${BASE}/expedicao`)
}

export function atualizarEstrategiaExpedicao(
  body: EstrategiaExpedicaoDto,
): Promise<EstrategiaExpedicaoDto> {
  return put<EstrategiaExpedicaoDto>(`${BASE}/expedicao`, body)
}
