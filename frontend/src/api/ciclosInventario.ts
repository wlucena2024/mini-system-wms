import { get, post, postIdempotente, put } from './client'
import type { UsuarioLogado } from './authTypes'

export interface TarefaCiclo {
  id: number
  produtoId: number
  sku: string
  produto: string
  enderecoId: number | null
  endereco: string | null
  saldoLoteId: number | null
  lote: string | null
  responsavelId: number | null
  responsavel: string | null
  prazo: string
  intervaloDias: number | null
  situacao: 'PENDENTE' | 'RECONTAGEM' | 'EM_APROVACAO' | 'CONCLUIDA' | 'CANCELADA'
  contagemId: number | null
  atrasada: boolean
}
export interface CadastroCiclo {
  produtoId: number
  enderecoId?: number
  saldoLoteId?: number
  responsavelId?: number
  prazo: string
  intervaloDias?: number
}

const base = '/inventarios/ciclos'
export const ciclosKey = ['inventario-ciclico'] as const
export const consultarCiclo = (id: number) => get<TarefaCiclo>(base + '/' + id)
export const listarCiclos = (pagina: number) => get<TarefaCiclo[]>(base, { pagina })
const baseColetor = '/inventarios/coletor'
export const listarCiclosColetor = (pagina: number) => get<TarefaCiclo[]>(baseColetor, { pagina })
export const registrarContagemCega = (tarefa: TarefaCiclo, quantidade: number) =>
  postIdempotente<{ id: number }>(baseColetor + (tarefa.situacao === 'RECONTAGEM'
    ? '/' + tarefa.contagemId + '/recontar' : '/' + tarefa.id), { quantidade })
export const criarCiclo = (dados: CadastroCiclo) => postIdempotente<TarefaCiclo>(base, dados)
export const listarResponsaveis = () => get<{ id: number; nome: string }[]>(base + '/responsaveis')
export const acuracidadeCiclos = () => get<{ inicio: string; contagens: number; exatas: number }[]>(base + '/acuracidade')
export const cancelarCiclo = (id: number) => post<TarefaCiclo>(base + '/' + id + '/cancelar')
export const atribuirCiclo = (id: number, responsavelId: number | null) =>
  put<TarefaCiclo>(base + '/' + id + '/responsavel', { responsavelId })

export const podeContarCiclo = (tarefa: TarefaCiclo, usuario: UsuarioLogado | null) =>
  tarefa.situacao === 'PENDENTE' && (!tarefa.responsavelId || usuario?.perfil === 'SUPERVISOR' || usuario?.id === tarefa.responsavelId)
