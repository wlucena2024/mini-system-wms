import { get, post } from './client'

export type TipoAlerta = 'ESTOQUE_BAIXO' | 'PEDIDO_ATRASADO' | 'DIVERGENCIA_SEPARACAO' | 'DIVERGENCIA_INVENTARIO' | 'RECEBIMENTO_ATRASADO' | 'DIVERGENCIA_RECEBIMENTO' | 'VALIDADE_LOTE' | 'BLOQUEIO_LOTE'
export type EstadoAlerta = 'ABERTOS' | 'CRITICOS' | 'ATENCAO' | 'RESOLVIDOS'

export interface AlertaOperacional {
  id: number
  tipo: TipoAlerta
  destinoId: number
  titulo: string
  detalhe: string
  critico: boolean
  abertoEm: string
  resolvidoEm: string | null
  lido: boolean
}

export interface ResumoAlertas {
  abertos: number
  criticos: number
  atencao: number
  resolvidos: number
  naoLidos: number
}

export function obterResumoAlertas() {
  return get<ResumoAlertas>('/alertas/central/resumo')
}

export function listarAlertasOperacionais(estado: EstadoAlerta, tipo: TipoAlerta | '', pagina: number) {
  return get<{ alertas: AlertaOperacional[]; temMais: boolean }>('/alertas/central', { estado, tipo, pagina })
}

export function marcarAlertaLido(id: number) {
  return post<void>(`/alertas/central/${id}/marcar-lido`)
}