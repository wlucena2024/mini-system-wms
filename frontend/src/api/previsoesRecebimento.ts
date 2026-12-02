import { get, post, postIdempotente } from './client'

export type SituacaoPrevisao = 'ABERTA' | 'PARCIAL' | 'RECEBIDA' | 'COM_DIVERGENCIA' | 'CANCELADA' | 'ENCERRADA'
export type DecisaoPrevisao = 'CANCELADA' | 'ENCERRADA'

export interface QuantidadesPrevisao {
  prevista: number
  recebida: number
  pendente: number
  excedente: number
}

export interface PrevisaoRecebimento extends QuantidadesPrevisao {
  id: number
  fornecedorId: number
  fornecedor: string
  referencia: string
  previstaPara: string
  situacao: SituacaoPrevisao
  atrasada: boolean
  motivo: string | null
  decididoPor: string | null
}

export interface DetalhePrevisao {
  previsao: PrevisaoRecebimento
  itens: (QuantidadesPrevisao & { produtoId: number; codigo: string; nome: string })[]
  notas: { id: number; notaFiscal: string | null; status: 'RASCUNHO' | 'CONFIRMADO' | 'CANCELADO'; data: string }[]
}

export interface CadastroPrevisao {
  fornecedorId: number
  referencia: string
  previstaPara: string
  itens: { produtoId: number; quantidade: number }[]
}

export const previsoesKey = ['previsoes-recebimento'] as const
export const rotaPrevisoesRecebimento = '/recebimentos/previsoes'
export const listarPrevisoes = (busca: string, pagina: number) =>
  get<PrevisaoRecebimento[]>(rotaPrevisoesRecebimento, { busca, pagina })
export const obterPrevisao = (id: number) => get<DetalhePrevisao>(rotaPrevisoesRecebimento + '/' + id)
export const criarPrevisao = (dados: CadastroPrevisao) => postIdempotente<DetalhePrevisao>(rotaPrevisoesRecebimento, dados)
export const decidirPrevisao = (id: number, decisao: DecisaoPrevisao, motivo: string) =>
  post<DetalhePrevisao>(rotaPrevisoesRecebimento + '/' + id + '/decidir', { decisao, motivo })

export const previsaoDisponivel = (previsao: PrevisaoRecebimento) =>
  previsao.situacao !== 'CANCELADA' && previsao.situacao !== 'ENCERRADA'

export const formatarDataPrevisao = (data: string) => data.split('-').reverse().join('/')
