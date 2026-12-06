import { del, get, post, put } from './client'
import { postLeituraColetor } from './leiturasColetor'

export interface EnderecoEstoque { id: number; codigo: string }

export interface TarefaArmazenagem {
  id: number
  recebimentoId: number
  nota: string | null
  sku: string
  produto: string
  lote: string | null
  quantidade: number
  destinoId: number | null
  destino: string | null
  situacao: 'PENDENTE' | 'CONCLUIDA' | 'CANCELADA'
  concluidoPor: string | null
  motivoCancelamento: string | null
}

export interface SugestaoReposicao {
  origemId: number
  origem: string
  saldoLoteId: number | null
  lote: string | null
  quantidade: number
}
export interface RegraReposicao {
  id: number
  produtoId: number
  sku: string
  produto: string
  destinoId: number
  destino: string
  minimo: number
  disponivel: number
  sugestao: SugestaoReposicao | null
}
export interface ExecucaoReposicao {
  origemId: number
  saldoLoteId: number | null
  quantidade: number
  etiquetaOrigem: string
  etiquetaDestino: string
  etiquetaLote?: string
}

const armazenagem = '/enderecos/armazenagem'
const reposicao = '/enderecos/reposicao-interna'
export const enderecosKey = ['enderecos', 'cadastro'] as const
export const armazenagemKey = ['armazenagem'] as const
export const reposicaoInternaKey = ['reposicao-interna'] as const

export const listarEnderecos = () => get<EnderecoEstoque[]>('/enderecos')
export const listarArmazenagem = (pendentes: boolean, pagina: number) =>
  get<TarefaArmazenagem[]>(armazenagem, { pendentes, pagina })
export const atribuirArmazenagem = (id: number, enderecoId: number) =>
  put<TarefaArmazenagem>(armazenagem + '/' + id + '/destino', { enderecoId })
export const cancelarArmazenagem = (id: number, motivo: string) =>
  post<TarefaArmazenagem>(armazenagem + '/' + id + '/cancelar', { motivo })
export const concluirArmazenagem = (id: number, endereco: string) =>
  postLeituraColetor<TarefaArmazenagem>(armazenagem + '/' + id + '/concluir', { endereco }, `Armazenagem #${id} · ${endereco}`)

export const listarReposicao = (pagina: number) => get<RegraReposicao[]>(reposicao, { pagina })
export const salvarRegraReposicao = (produtoId: number, destinoId: number, minimo: number) =>
  post<RegraReposicao>(reposicao, { produtoId, destinoId, minimo })
export const excluirRegraReposicao = (id: number) => del<void>(reposicao + '/' + id)
export const confirmarReposicao = (id: number, dados: ExecucaoReposicao) =>
  postLeituraColetor<RegraReposicao>(reposicao + '/' + id + '/repor', dados, `Reposição #${id} · ${dados.etiquetaDestino}`)
