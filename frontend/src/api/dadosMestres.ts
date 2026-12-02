import { get, postIdempotente, put } from './client'

export const PAPEIS_ENTIDADE = {
  CLIENTE: { singular: 'Cliente', plural: 'Clientes', rota: 'clientes' },
  FORNECEDOR: { singular: 'Fornecedor', plural: 'Fornecedores', rota: 'fornecedores' },
  TRANSPORTADORA: { singular: 'Transportadora', plural: 'Transportadoras', rota: 'transportadoras' },
} as const

export type PapelEntidade = keyof typeof PAPEIS_ENTIDADE

export interface CadastroEntidade {
  nome: string
  documento: string | null
  papeis: PapelEntidade[]
  email: string | null
  telefone: string | null
  endereco: string | null
  ativo: boolean
}

export interface Entidade extends CadastroEntidade { id: number }
export interface OpcaoEntidade { id: number; nome: string }

const BASE = '/catalogo/dados-mestres'
export const listarEntidades = (papel: PapelEntidade, busca: string, pagina: number) =>
  get<Entidade[]>(BASE, { papel, busca, pagina })
export const salvarEntidade = (dados: CadastroEntidade, id?: number) => id === undefined
  ? postIdempotente<Entidade>(BASE, dados) : put<Entidade>(BASE + '/' + id, dados)
export const listarOpcoesEntidade = (papel: PapelEntidade, busca: string, pagina: number) =>
  get<OpcaoEntidade[]>('/catalogo/' + PAPEIS_ENTIDADE[papel].rota, { busca, pagina })
