import { get, post, put } from './client'

export interface PreferenciasMenu {
  grupos: { nome: string; rotas: string[] }[]
  atalhos: string[]
  ocultas: string[]
}
export interface ConfiguracaoMenu { versao: number; preferencias: PreferenciasMenu }
export interface AutorizacaoMenu { codigo: string; expiraEm: string; configuracao: ConfiguracaoMenu }

export const chaveMenu = (id?: number | null) => ['menu-unidade', id] as const
export const obterMenu = () => get<ConfiguracaoMenu>('/menu')
export const autorizarMenu = (senha: string) => post<AutorizacaoMenu>('/menu/autorizar', { senha })
export const salvarMenu = (codigo: string, versao: number, preferencias: PreferenciasMenu) =>
  put<ConfiguracaoMenu>('/menu', { codigo, versao, preferencias })
