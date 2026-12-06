import { useQuery } from '@tanstack/react-query'
import { get } from '../api/client'
import type { PedidoResponse, ProdutoResponse, UnidadeResponse } from '../api/types'

type ProdutoOpcao = Pick<ProdutoResponse, 'id' | 'codigo' | 'nome'>
type ProdutoPedido = ProdutoOpcao & Pick<ProdutoResponse, 'precoVenda'>
export type SaldoEstoque = Pick<ProdutoResponse, 'id' | 'codigo' | 'nome' | 'estoqueMinimo'
  | 'saldoFisico' | 'saldoReservado' | 'saldoDisponivel' | 'custoMedioUnitario' | 'valorEstoque' | 'controlaLote'>

export function useSaldosEstoque(enabled = true) {
  return useQuery({ queryKey: ['produtos', 'estoque'], enabled, queryFn: () => get<SaldoEstoque[]>('/estoque') })
}

export function useProdutosParaPedido(enabled: boolean) {
  return useQuery({ queryKey: ['produtos', 'opcoes', 'pedidos'], enabled,
    queryFn: () => get<ProdutoPedido[]>('/catalogo/produtos-pedido') })
}

export function useProdutosParaRecebimento() {
  return useQuery({ queryKey: ['produtos', 'opcoes', 'recebimentos'],
    queryFn: () => get<(ProdutoOpcao & Pick<ProdutoResponse, 'controlaLote'>)[]>('/catalogo/produtos-recebimento') })
}

export function useUnidadesParaProduto() {
  return useQuery({ queryKey: ['unidades', 'opcoes', 'produtos'],
    queryFn: () => get<Pick<UnidadeResponse, 'id' | 'sigla' | 'descricao'>[]>('/catalogo/unidades-produto') })
}

export function usePedidosParaExpedicao() {
  return useQuery({ queryKey: ['pedidos', 'opcoes', 'expedicoes'],
    queryFn: () => get<Pick<PedidoResponse, 'id' | 'numero' | 'cliente'>[]>('/catalogo/pedidos-expedicao') })
}

export function usePeriodoDashboard() {
  return useQuery({ queryKey: ['estrategias', 'pedido', 'periodo-dashboard'],
    queryFn: () => get<{ diasSemanaDashboard: number }>('/dashboard/periodo') })
}
