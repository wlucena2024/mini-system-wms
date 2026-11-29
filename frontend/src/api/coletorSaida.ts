import { get, post } from './client'
import type { ProdutoEmbalagemResponse } from './types'

export type EtapaSaida = 'separacao' | 'expedicao'

export interface DocumentoColetorSaida {
  id: number
  pedidoNumero: string
  cliente: string | null
  transportadora: string | null
}

export interface ConferenciaSaida {
  documento: DocumentoColetorSaida
  itens: {
    produtoId: number
    produtoCodigo: string
    produtoNome: string
    unidadeSigla: string
    quantidade: number
    quantidadeConferida: number
    embalagens: ProdutoEmbalagemResponse[]
  }[]
}

const BASE = '/expedicoes/coletor'

export function statusColetoresSaida() {
  return get<{ ativo: boolean }>(BASE + '/status')
}

export function listarDocumentosSaida(etapa: EtapaSaida) {
  return get<DocumentoColetorSaida[]>(`${BASE}/${etapa}`)
}

export function obterConferenciaSaida(etapa: EtapaSaida, id: number) {
  return get<ConferenciaSaida>(`${BASE}/${etapa}/${id}`)
}

export function registrarLeituraSaida(etapa: EtapaSaida, id: number, codigo: string) {
  return post<ConferenciaSaida>(`${BASE}/${etapa}/${id}/ler`, { codigo })
}

export function desfazerLeituraSaida(etapa: EtapaSaida, id: number, produtoId: number) {
  return post<ConferenciaSaida>(`${BASE}/${etapa}/${id}/desfazer/${produtoId}`)
}

export function concluirColetorSaida(etapa: EtapaSaida, id: number) {
  return post<void>(`${BASE}/${etapa}/${id}/concluir`)
}
