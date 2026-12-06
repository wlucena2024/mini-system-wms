import { get, post, postIdempotente } from './client'
import { exigirLeiturasResolvidas, postLeituraColetor } from './leiturasColetor'

export const criteriosOnda = { ROTA: 'Rota', TRANSPORTADORA: 'Transportadora', HORARIO_CORTE: 'Horário de corte' } as const
export type CriterioOnda = keyof typeof criteriosOnda
export interface Onda {
  id: number
  criterio: CriterioOnda
  referencia: string
  situacao: 'ABERTA' | 'ENCERRADA' | 'CANCELADA'
  pedidos: number
}
export interface PassoOnda {
  produtoId: number
  sku: string
  produto: string
  enderecoId: number | null
  endereco: string | null
  saldoLoteId: number | null
  lote: string | null
  restante: number
  bloqueado: boolean
}
export interface PedidoOnda {
  id: number
  numero: string
  situacao: 'PENDENTE' | 'PRONTO' | 'DIVERGENCIA' | 'SEPARADO' | 'LIBERADO' | 'INDISPONIVEL'
  motivo: string | null
  caixaCodigo: string | null
  passos: PassoOnda[]
}
export interface DetalheOnda { onda: Onda; pedidos: PedidoOnda[] }

const base = '/expedicoes/ondas'
export const ondasKey = ['ondas-separacao'] as const
export const listarOndas = (pagina: number) => get<Onda[]>(base, { pagina })
export const consultarOnda = (id: number) => get<DetalheOnda>(base + '/' + id)
export const listarPedidosElegiveis = () => get<{ id: number; numero: string; cliente: string | null }[]>(base + '/elegiveis')
export const criarOnda = (criterio: CriterioOnda, referencia: string, pedidos: number[]) =>
  postIdempotente<DetalheOnda>(base, { criterio, referencia, pedidos })
export function lerNaOnda(id: number, pedido: PedidoOnda, passo: PassoOnda, codigo: string, caixaCodigo?: string) {
  return postLeituraColetor<PedidoOnda>(base + '/' + id + '/ler', {
    pedidoId: pedido.id, produtoId: passo.produtoId, enderecoId: passo.enderecoId, saldoLoteId: passo.saldoLoteId, codigo, caixaCodigo,
  }, `Onda #${id} · Pedido ${pedido.numero} · ${codigo}`)
}
export const concluirPedidoOnda = (id: number, pedido: number) => {
  exigirLeiturasResolvidas()
  return post<PedidoOnda>(base + '/' + id + '/pedidos/' + pedido + '/concluir')
}
export const encerrarOnda = (id: number, cancelar: boolean) => {
  exigirLeiturasResolvidas()
  return post<Onda>(base + '/' + id + (cancelar ? '/cancelar' : '/encerrar'))
}
