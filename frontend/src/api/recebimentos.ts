import { get, post, postIdempotente, put } from './client'
import { exigirLeiturasResolvidas, postLeituraColetor } from './leiturasColetor'
import type { LoginRequest } from './authTypes'
import type { CadastroRecebimentoRequest, RecebimentoResponse } from './types'

const BASE = '/recebimentos'

export function listarRecebimentos(): Promise<RecebimentoResponse[]> {
  return get<RecebimentoResponse[]>(BASE)
}

export function obterRecebimento(id: number): Promise<RecebimentoResponse> {
  return get<RecebimentoResponse>(`${BASE}/${id}`)
}

export function criarRecebimento(
  body: CadastroRecebimentoRequest,
  chave: string,
): Promise<RecebimentoResponse> {
  return postIdempotente<RecebimentoResponse>(BASE, body, chave)
}

export function confirmarRecebimento(id: number): Promise<RecebimentoResponse> {
  return post<RecebimentoResponse>(`${BASE}/${id}/confirmar`)
}

export function cancelarRecebimento(id: number): Promise<RecebimentoResponse> {
  return post<RecebimentoResponse>(`${BASE}/${id}/cancelar`)
}

export function editarRecebimento(id: number, body: CadastroRecebimentoRequest) {
  return put<RecebimentoResponse>(`${BASE}/${id}`, body)
}

export function reabrirRecebimento(id: number, credenciais: LoginRequest) {
  return post<RecebimentoResponse>(`${BASE}/${id}/reabrir`, credenciais)
}

export function obterStatusColetor() {
  return get<{ ativo: boolean }>(`${BASE}/coletor`)
}

export function conferirItem(id: number, ean13: string, variacao: 1 | -1, codigoLote?: string) {
  return postLeituraColetor<RecebimentoResponse>(`${BASE}/${id}/coletor/conferir`, { ean13, variacao, codigoLote },
    `Recebimento #${id} · ${ean13}`)
}

export function concluirColetor(id: number) {
  exigirLeiturasResolvidas()
  return post<RecebimentoResponse>(`${BASE}/${id}/coletor/concluir`)
}

export function desfazerLeitura(id: number, produtoId: number, codigoLote?: string) {
  exigirLeiturasResolvidas()
  return post<RecebimentoResponse>(`${BASE}/${id}/coletor/desfazer/${produtoId}`, undefined, { codigoLote })
}
