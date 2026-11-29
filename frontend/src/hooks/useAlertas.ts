import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  listarAlertas,
  listarProdutosBaixoEstoque,
  marcarAlertaLido,
} from '../api/alertas'
import type { AlertaResponse, ProdutoBaixoEstoqueResponse } from '../api/types'

const ALERTAS_KEY = ['alertas'] as const
const BAIXO_ESTOQUE_KEY = ['alertas', 'baixo-estoque'] as const

/** Lista alertas nao lidos. */
export function useAlertas(enabled = true) {
  return useQuery<AlertaResponse[]>({
    queryKey: ALERTAS_KEY,
    queryFn: () => listarAlertas(),
    enabled,
    refetchInterval: 30_000,
  })
}

/** Lista produtos atualmente com saldo abaixo do estoque minimo. */
export function useProdutosBaixoEstoque() {
  return useQuery<ProdutoBaixoEstoqueResponse[]>({
    queryKey: BAIXO_ESTOQUE_KEY,
    queryFn: () => listarProdutosBaixoEstoque(),
    refetchInterval: 30_000,
  })
}

/** Marca um alerta como lido, invalidando as duas consultas de alertas. */
export function useMarcarAlertaLido() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (id: number) => marcarAlertaLido(id),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ALERTAS_KEY })
      queryClient.invalidateQueries({ queryKey: BAIXO_ESTOQUE_KEY })
    },
  })
}
