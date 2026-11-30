import { get } from './client'
import type { MovimentacaoResponse, TipoMovimentacao } from './types'

const BASE = '/movimentacoes'

export interface ListarMovimentacoesFiltro {
  tipo?: TipoMovimentacao
  produtoId?: number
  transacaoId?: string
  inicio?: string
  fim?: string
  origemTipo?: string
  documento?: string
  pagina?: number
}

export function listarMovimentacoes(
  filtro: ListarMovimentacoesFiltro = {},
): Promise<MovimentacaoResponse[]> {
  return get<MovimentacaoResponse[]>(BASE, {
    tipo: filtro.tipo,
    produtoId: filtro.produtoId,
    transacaoId: filtro.transacaoId,
    inicio: filtro.inicio,
    fim: filtro.fim,
    origemTipo: filtro.origemTipo,
    documento: filtro.documento,
    pagina: filtro.pagina,
  })
}
