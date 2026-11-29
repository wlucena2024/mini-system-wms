import { post } from './client.ts'
import type { LoginRequest, LoginResponse } from './authTypes.ts'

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
