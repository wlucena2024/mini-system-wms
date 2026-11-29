import { useQuery } from '@tanstack/react-query'
import { listarMovimentacoes } from '../api/movimentacoes'
import type { ListarMovimentacoesFiltro } from '../api/movimentacoes'
import type { MovimentacaoResponse } from '../api/types'

const MOVIMENTACOES_KEY = ['movimentacoes'] as const

/** Lista o log de movimentações de estoque com filtros opcionais. */
export function useMovimentacoes(filtro: ListarMovimentacoesFiltro = {}) {
  return useQuery<MovimentacaoResponse[]>({
    queryKey: [...MOVIMENTACOES_KEY, filtro],
    queryFn: () => listarMovimentacoes(filtro),
  })
}
