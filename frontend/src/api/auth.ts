import { get, post, postComToken } from './client.ts'
import type { LoginRequest, LoginResponse, UsuarioLogado } from './authTypes.ts'

export const consultarSessao = () => get<UsuarioLogado>('/auth/eu')

/** Login de supervisor/operador de armazem ou loja. */
export function loginArmazem(body: LoginRequest): Promise<LoginResponse> {
  return post<LoginResponse>('/auth/login', body)
}

/** Login do administrador geral. */
export function loginAdmin(body: LoginRequest): Promise<LoginResponse> {
  return post<LoginResponse>('/auth/admin/login', body)
}

export function alterarSenhaObrigatoria(novaSenha: string): Promise<LoginResponse> {
  return post<LoginResponse>('/auth/alterar-senha', { novaSenha })
}

export function prepararMfa(token: string) {
  return postComToken<{ chaveManual: string | null }>('/auth/admin/mfa/preparar', token)
}

export function verificarMfa(token: string, codigo: string) {
  return postComToken<{ sessao: LoginResponse; codigosRecuperacao: string[] }>('/auth/admin/mfa/verificar', token, { codigo })
}
