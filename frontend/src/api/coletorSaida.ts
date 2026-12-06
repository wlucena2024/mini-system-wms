import { get, post } from './client'
import { exigirLeiturasResolvidas, postLeituraColetor } from './leiturasColetor'
import type { Checkout } from './checkout'
import type { FluxoSaida, ProdutoEmbalagemResponse } from './types'

export type EtapaSaida = 'separacao' | 'expedicao'

export interface DocumentoColetorSaida {
  fluxoSaida?: FluxoSaida | null
  id: number
  pedidoNumero: string
  cliente: string | null
  transportadora: string | null
}

export interface ConferenciaSaida {
  checkout: Checkout | null
  divergenciaPendente?: string | null
  documento: DocumentoColetorSaida
  itens: {
    produtoId: number
    produtoCodigo: string
    produtoNome: string
    unidadeSigla: string
    quantidade: number
    quantidadeConferida: number
    embalagens: ProdutoEmbalagemResponse[]
    lotes?: { saldoId: number; lote: string; validade: string; enderecoId: number | null; endereco: string | null; quantidade: number; separadas: number; bloqueado: boolean }[]
    enderecos?: { enderecoId: number; codigo: string; quantidade: number; separadas: number }[]
  }[]
}

const BASE = '/expedicoes/coletor'

export function statusColetoresSaida() {
  return get<{ ativo: boolean; checkoutAtivo: boolean; checkoutDisponivel: boolean }>(BASE + '/status')
}

export function listarDocumentosSaida(etapa: EtapaSaida) {
  return get<DocumentoColetorSaida[]>(`${BASE}/${etapa}`)
}

export function obterConferenciaSaida(etapa: EtapaSaida, id: number) {
  return get<ConferenciaSaida>(`${BASE}/${etapa}/${id}`)
}

export function registrarLeituraSaida(etapa: EtapaSaida, id: number, codigo: string, enderecoId?: number, saldoLoteId?: number) {
  return postLeituraColetor<ConferenciaSaida>(`${BASE}/${etapa}/${id}/ler`, { codigo, enderecoId, saldoLoteId },
    `${etapa === 'separacao' ? 'Separação' : 'Expedição'} #${id} · ${codigo}`)
}

export function desfazerLeituraSaida(etapa: EtapaSaida, id: number, produtoId: number) {
  exigirLeiturasResolvidas()
  return post<ConferenciaSaida>(`${BASE}/${etapa}/${id}/desfazer/${produtoId}`)
}

export function concluirColetorSaida(etapa: EtapaSaida, id: number) {
  exigirLeiturasResolvidas()
  return post<void>(`${BASE}/${etapa}/${id}/concluir`)
}

export type DecisaoSeparacao = 'RETOMAR' | 'PARCIAL' | 'CANCELAR'

export function apontarDivergenciaSaida(id: number, motivo: string) {
  exigirLeiturasResolvidas()
  return post<ConferenciaSaida>(`${BASE}/separacao/${id}/divergencia`, { motivo })
}

export function decidirDivergenciaSaida(id: number, acao: DecisaoSeparacao) {
  exigirLeiturasResolvidas()
  return post<void>(`${BASE}/separacao/${id}/divergencia/decidir`, { acao })
}
