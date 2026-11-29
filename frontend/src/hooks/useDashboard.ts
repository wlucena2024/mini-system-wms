import { useResumoFinanceiro } from './useFinanceiro'
import { useRelatorioPedidos } from './usePedidos'
import type { RelatorioPedidoFiltro } from '../api/pedidos'

/**
 * Dados do Dashboard para o periodo selecionado:
 * - relatorio de pedidos fisico vs virtual (quantidades);
 * - resumo financeiro (entradas e vendas em R$).
 *
 * Passe `null` enquanto o periodo ainda nao for valido (datas vazias ou
 * inicio > fim): as consultas ficam desabilitadas e nenhuma requisicao e feita.
 */
export function useDashboard(periodo: RelatorioPedidoFiltro | null) {
  const filtro = periodo ?? {}
  const enabled = periodo !== null
  const relatorioQuery = useRelatorioPedidos(filtro, { enabled })
  const financeiroQuery = useResumoFinanceiro(filtro, { enabled })
  return { relatorioQuery, financeiroQuery }
}
