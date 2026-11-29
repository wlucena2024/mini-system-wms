import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  cancelarPedido,
  criarPedido,
  importarPedidosCsv,
  listarPedidos,
  obterRelatorioPedidos,
} from '../api/pedidos'
import type { ImportarCsvParams, ListarPedidosFiltro, RelatorioPedidoFiltro } from '../api/pedidos'
import type {
  CadastroPedidoRequest,
  PedidoResponse,
  RelatorioPedidoResponse,
} from '../api/types'

const PEDIDOS_KEY = ['pedidos'] as const

/** Lista pedidos com filtros opcionais (tipo/inicio/fim). */
export function usePedidos(filtro: ListarPedidosFiltro = {}) {
  return useQuery<PedidoResponse[]>({
    queryKey: [...PEDIDOS_KEY, filtro],
    queryFn: () => listarPedidos(filtro),
  })
}

/** Relatorio fisico vs virtual por periodo. */
export function useRelatorioPedidos(
    filtro: RelatorioPedidoFiltro = {},
    options: { enabled?: boolean } = {},
) {
  return useQuery<RelatorioPedidoResponse>({
    queryKey: [...PEDIDOS_KEY, 'relatorio', filtro.inicio ?? null, filtro.fim ?? null],
    queryFn: () => obterRelatorioPedidos(filtro),
    enabled: options.enabled ?? true,
  })
}

export function useCriarPedido() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: CadastroPedidoRequest) => criarPedido(body),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: PEDIDOS_KEY })
      queryClient.invalidateQueries({ queryKey: ['produtos'] })
    },
  })
}

export function useCancelarPedido() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (id: number) => cancelarPedido(id),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: PEDIDOS_KEY })
      queryClient.invalidateQueries({ queryKey: ['produtos'] })
    },
  })
}

export function useImportarPedidosCsv() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (params: { csvBody: string; params: ImportarCsvParams }) =>
        importarPedidosCsv(params.csvBody, params.params),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: PEDIDOS_KEY })
      queryClient.invalidateQueries({ queryKey: ['produtos'] })
    },
  })
}
