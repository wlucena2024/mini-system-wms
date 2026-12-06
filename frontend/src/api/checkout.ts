import { del, get, post, postIdempotente } from './client'
import { exigirLeiturasResolvidas, postLeituraColetor } from './leiturasColetor'
import type { DocumentoColetorSaida } from './coletorSaida'

export interface CheckoutVolume {
  id: number
  codigo: string
  caixaFechada: boolean
  lidoEm: string | null
  lidoPor: string | null
  itens: { produtoId: number; quantidade: number }[]
}

export interface Checkout {
  pedidoId: number
  pedidoNumero: string
  concluidoEm: string | null
  expedicaoId: number | null
  produtos: { id: number; codigo: string; nome: string; unidade: string; previsto: number; embalado: number }[]
  volumes: CheckoutVolume[]
}

const BASE = '/expedicoes/checkout'

export const listarCheckouts = () => get<DocumentoColetorSaida[]>(BASE)
export const obterCheckout = (pedidoId: number) => get<Checkout>(BASE + '/' + pedidoId)
export const criarVolume = (pedidoId: number) => {
  exigirLeiturasResolvidas()
  return postIdempotente<Checkout>(BASE + '/' + pedidoId + '/volumes', {})
}
export type ModoLeituraCheckout = 'AUTOMATICO' | 'CAIXA_FECHADA' | 'TRANSFERIR'

export const lerProduto = (pedidoId: number, volumeId: number | undefined, codigo: string, embalagens: number,
  modo: ModoLeituraCheckout) => postLeituraColetor<Checkout>(BASE + '/' + pedidoId + '/ler',
    { codigo, embalagens, volumeId, modo }, `Checkout #${pedidoId} · ${codigo}`)
export const retirarProduto = (pedidoId: number, volumeId: number, produtoId: number) => {
  exigirLeiturasResolvidas()
  return del<Checkout>(BASE + '/' + pedidoId + '/volumes/' + volumeId + '/itens/' + produtoId)
}
export const excluirVolume = (pedidoId: number, volumeId: number) => {
  exigirLeiturasResolvidas()
  return del<Checkout>(BASE + '/' + pedidoId + '/volumes/' + volumeId)
}
export const concluirCheckout = (pedidoId: number) => {
  exigirLeiturasResolvidas()
  return post<Checkout>(BASE + '/' + pedidoId + '/concluir')
}
export const reabrirCheckout = (pedidoId: number) => {
  exigirLeiturasResolvidas()
  return post<Checkout>(BASE + '/' + pedidoId + '/reabrir')
}
