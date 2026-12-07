import { get, post, put } from './client'

export type TipoAlerta = 'ESTOQUE_BAIXO' | 'PEDIDO_ATRASADO' | 'DIVERGENCIA_SEPARACAO' | 'DIVERGENCIA_INVENTARIO'
  | 'RECEBIMENTO_ATRASADO' | 'DIVERGENCIA_RECEBIMENTO' | 'VALIDADE_LOTE' | 'BLOQUEIO_LOTE'
  | 'COLETA_ATRASADA' | 'ENTREGA_ATRASADA'
export type EstadoAlerta = 'ABERTOS' | 'CRITICOS' | 'ATENCAO' | 'RESOLVIDOS'
export type SituacaoTratativa = 'PENDENTE' | 'EM_ANDAMENTO' | 'ACAO_CONCLUIDA'
export interface RegistroTratativa {
  revisao: number
  responsavelId: number
  responsavel: string
  proximaAcao: string
  prazo: string
  situacao: SituacaoTratativa
  registradaPor: string
  registradaEm: string
}
export interface Tratativa {
  podeAtribuir: boolean
  podeAtualizar: boolean
  responsaveis: { id: number; nome: string }[]
  historico: RegistroTratativa[]
}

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
  tratativa?: { responsavel: string; prazo: string; situacao: SituacaoTratativa; atrasada: boolean } | null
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

export function obterTratativa(id: number) {
  return get<Tratativa>(`/alertas/central/${id}/tratativa`)
}

export function salvarTratativa(id: number, registro: Pick<RegistroTratativa, 'revisao' | 'responsavelId' | 'proximaAcao' | 'prazo' | 'situacao'>) {
  return put<Tratativa>(`/alertas/central/${id}/tratativa`, registro)
}
