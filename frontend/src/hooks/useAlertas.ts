import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { listarAlertasOperacionais, marcarAlertaLido, obterResumoAlertas } from '../api/alertas'
import type { EstadoAlerta, TipoAlerta } from '../api/alertas'

const ALERTAS_KEY = ['alertas'] as const

export function useResumoAlertas(enabled = true) {
  return useQuery({
    queryKey: [...ALERTAS_KEY, 'resumo'],
    queryFn: obterResumoAlertas,
    enabled,
    refetchInterval: 30_000,
  })
}

export function useAlertasOperacionais(estado: EstadoAlerta, tipo: TipoAlerta | '', pagina: number) {
  return useQuery({
    queryKey: [...ALERTAS_KEY, 'fila', estado, tipo, pagina],
    queryFn: () => listarAlertasOperacionais(estado, tipo, pagina),
    refetchInterval: 30_000,
  })
}

export function useMarcarAlertaLido() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: marcarAlertaLido,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ALERTAS_KEY }),
  })
}