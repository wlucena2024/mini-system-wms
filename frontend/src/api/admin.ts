import { get, post, put } from './client'
import type { ArmazemResponse, EventoAdmin, PermissaoTela, SenhaTemporariaResponse, StatusArmazem, UsuarioUnidade } from './authTypes'

export function buscarUnidade(id: number) {
  return get<ArmazemResponse>(`/admin/armazens/${id}`)
}

function rotaUsuarios(unidadeId?: number) {
  return unidadeId === undefined ? '/usuarios' : `/admin/armazens/${unidadeId}/usuarios`
}

export function listarUsuariosDaUnidade(id?: number) {
  return get<UsuarioUnidade[]>(rotaUsuarios(id))
}

export interface CadastroOperador {
  nome: string
  login: string
  gerenciaUsuarios?: boolean
  permissoesTelas?: PermissaoTela[]
  funcaoSeparador?: boolean
  funcaoConferente?: boolean
}

export function editarMeuAcesso(permissoesTelas: PermissaoTela[], funcaoSeparador: boolean, funcaoConferente: boolean) {
  return put<{ reautenticar: boolean }>('/usuarios/meu-acesso', { permissoesTelas, funcaoSeparador, funcaoConferente })
}

export function criarOperador(unidadeId: number | undefined, cadastro: CadastroOperador) {
  return post<SenhaTemporariaResponse>(rotaUsuarios(unidadeId), cadastro)
}

export function editarOperador(unidadeId: number | undefined, usuarioId: number, cadastro: CadastroOperador) {
  return put<UsuarioUnidade>(`${rotaUsuarios(unidadeId)}/${usuarioId}`, cadastro)
}

export function alterarSituacaoOperador(unidadeId: number | undefined, usuarioId: number, status: StatusArmazem, motivo?: string) {
  return put<UsuarioUnidade>(`${rotaUsuarios(unidadeId)}/${usuarioId}/situacao`, { status, motivo })
}

export function redefinirSenhaOperador(unidadeId: number | undefined, usuarioId: number) {
  return post<SenhaTemporariaResponse>(`${rotaUsuarios(unidadeId)}/${usuarioId}/redefinir-senha`)
}

export function listarHistoricoAdmin(antesDe: number | undefined, unidadeId: number | undefined) {
  return get<{ eventos: EventoAdmin[]; temProxima: boolean }>('/admin/historico', { antesDe, unidadeId })
}
