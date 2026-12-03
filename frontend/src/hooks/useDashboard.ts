import { useQuery } from '@tanstack/react-query'
import { get } from '../api/client'
import type { StatusOperacionalPedido, StatusPedido } from '../api/types'
import type { PeriodoSelecionado } from '../components/PeriodoDashboard'

export type GrupoPedido = 'ABERTOS' | 'RESERVADOS' | 'ATRASADOS' | 'SEPARACAO' | 'CONFERENCIA' | 'CONFERIDOS' | 'EXPEDIDOS'

export interface TrackingPedidos {
  abertos: number
  reservados: number
  atrasados: number
  separacao: number
  conferencia: number
  conferidos: number
  expedidos: number
  prazoDias: number
}

interface PedidoTracking {
  id: number
  numero: string
  cliente: string | null
  status: StatusPedido
  statusOperacional?: StatusOperacionalPedido
  data: string
  criadoEm: string | null
  prazo: string
  processadas: number
  previstas: number
  expedicaoId?: number | null
}

interface ResumoEstoque {
  produtos: number
  unidades: number
  reservadas: number
  abaixoMinimo: number
  valor: number
  semCusto: number
  inventariados: number
  semDivergencia: number
}

export type EtapaOperacional = 'SEPARACAO' | 'CONFERENCIA' | 'RECEBIMENTO' | 'EXPEDICAO'

export interface DesempenhoOperacional {
  etapa: EtapaOperacional
  usuarioId: number | null
  usuario: string | null
  noRanking: boolean
  documentos: number
  unidades: number
  volumes: number
  tempoMedioSegundos: number | null
  tempoTotalSegundos: number | null
  temposMedidos: number
}

export function useTrackingPedidos() {
  return useQuery({
    queryKey: ['dashboard', 'pedidos'],
    queryFn: () => get<TrackingPedidos>('/dashboard/pedidos'),
    refetchInterval: 30_000,
  })
}

export function usePedidosDoTracking(grupo: GrupoPedido | null, pagina: number) {
  return useQuery({
    queryKey: ['dashboard', 'pedidos', grupo, pagina],
    queryFn: () => get<{ pedidos: PedidoTracking[]; temMais: boolean }>('/dashboard/pedidos/' + grupo, { pagina }),
    enabled: grupo !== null,
    refetchInterval: 30_000,
  })
}

export function useAcuracidadeEstoque() {
  return useQuery({
    queryKey: ['dashboard', 'estoque'],
    queryFn: () => get<ResumoEstoque>('/dashboard/estoque'),
  })
}

export function useDesempenhoOperacional({ inicio, fim }: PeriodoSelecionado) {
  return useQuery({
    queryKey: ['dashboard', 'operacional', inicio, fim],
    queryFn: () => get<DesempenhoOperacional[]>('/dashboard/operacional', { inicio, fim }),
  })
}