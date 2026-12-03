import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  cancelarPedido,
  criarPedido,
  importarPedidosCsv,
  listarPaginaPedidos,
  obterRelatorioPedidos,
} from '../api/pedidos'
import type { ImportarCsvParams, ListarPedidosFiltro, RelatorioPedidoFiltro } from '../api/pedidos'
import type { CadastroPedidoRequest, RelatorioPedidoResponse } from '../api/types'

const PEDIDOS_KEY = ['pedidos'] as const

/** Lista pedidos com filtros opcionais (tipo/inicio/fim). */
export function usePedidos(filtro: ListarPedidosFiltro, somenteReservas: boolean, pagina: number, busca: string) {
  return useQuery({
    queryKey: [...PEDIDOS_KEY, somenteReservas ? 'reservas' : 'listar', filtro, pagina, busca],
    queryFn: () => listarPaginaPedidos(filtro, somenteReservas, pagina, busca),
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
    mutationFn: ({ body, chave }: { body: CadastroPedidoRequest; chave: string }) => criarPedido(body, chave),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: PEDIDOS_KEY })
      queryClient.invalidateQueries({ queryKey: ['produtos'] })
      queryClient.invalidateQueries({ queryKey: ['coletor-saida'] })
    },
  })
}

export function useCancelarPedido(somenteReserva = false) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (id: number) => cancelarPedido(id, somenteReserva),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['alertas'] })
      queryClient.invalidateQueries({ queryKey: PEDIDOS_KEY })
      queryClient.invalidateQueries({ queryKey: ['produtos'] })
      queryClient.invalidateQueries({ queryKey: ['coletor-saida'] })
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
      queryClient.invalidateQueries({ queryKey: ['coletor-saida'] })
    },
  })
}
