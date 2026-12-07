// Tipos de autenticacao e administracao de armazens.

export type PerfilUsuario = 'MASTER' | 'SUPERVISOR' | 'OPERADOR'
export type TipoArmazem = 'ARMAZEM' | 'LOJA'
export type TipoDocumento = 'CPF' | 'CNPJ'
export type StatusArmazem = 'ATIVO' | 'INATIVO' | 'SUSPENSO'
export type PermissaoTela = 'DASHBOARD' | 'ALERTAS' | 'UNIDADES' | 'PRODUTOS' | 'PEDIDOS' | 'RESERVAS'
  | 'RECEBIMENTOS' | 'EXPEDICOES' | 'ESTOQUE' | 'MOVIMENTACOES' | 'ESTRATEGIAS' | 'ESTRATEGIAS_EDITAR' | 'INTEGRACOES' | 'DADOS_MESTRES' | 'PORTARIA'

export interface UsuarioLogado {
  id: number
  nome: string
  login: string
  perfil: PerfilUsuario
  armazemId: number | null
  armazemNome: string | null
  armazemSlug?: string | null
  armazemTipo: TipoArmazem | null
  trocaSenhaObrigatoria?: boolean
  gerenciaUsuarios?: boolean
  demonstracao?: boolean
  permissoesTelas?: PermissaoTela[]
}

export function podeGerenciarUsuarios(usuario: UsuarioLogado | null): boolean {
  return usuario?.perfil === 'SUPERVISOR' || (usuario?.perfil === 'OPERADOR' && usuario.gerenciaUsuarios === true)
}

export interface SenhaTemporariaResponse {
  login: string
  senhaTemporaria: string
}

export interface LoginRequest {
  login: string
  senha: string
}

export interface LoginResponse {
  token: string
  /** Instante de expiracao (ISO-8601, UTC). */
  expiraEm: string
  usuario: UsuarioLogado
  mfaPendente?: boolean
}

export interface UsuarioUnidade {
  id: number
  nome: string
  login: string
  perfil: PerfilUsuario
  ativo: boolean
  trocaSenhaObrigatoria: boolean
  ultimoLoginEm: string | null
  gerenciaUsuarios: boolean
  motivoSuspensao: string | null
  permissoesTelas: PermissaoTela[]
  funcaoSeparador: boolean
  funcaoConferente: boolean
}

export interface EventoAdmin {
  id: number
  ocorridoEm: string
  administradorNome: string
  administradorLogin: string
  acao: string
  armazemId: number
  armazemNome: string
  usuarioLogin: string | null
}

export interface SupervisorRequest {
  nome: string
  login: string
  senha: string
}

export interface ArmazemRequest {
  slug?: string
  tipo: TipoArmazem
  tipoDocumento: TipoDocumento
  documento: string
  nome: string
  nomeFantasia?: string | null
  inscricaoEstadual?: string | null
  inscricaoMunicipal?: string | null
  regimeTributario?: string | null
  cnae?: string | null
  cep: string
  logradouro: string
  numero: string
  complemento?: string | null
  bairro: string
  cidade: string
  uf: string
  /** Obrigatorio apenas no cadastro. */
  supervisor?: SupervisorRequest | null
}

export interface ArmazemResponse {
  slug: string
  id: number
  tipo: TipoArmazem
  tipoDocumento: TipoDocumento
  /** Somente digitos. */
  documento: string
  nome: string
  nomeFantasia: string | null
  inscricaoEstadual: string | null
  inscricaoMunicipal: string | null
  regimeTributario: string | null
  cnae: string | null
  cep: string
  logradouro: string
  numero: string
  complemento: string | null
  bairro: string
  cidade: string
  uf: string
  status: StatusArmazem
  motivoStatus: string | null
  supervisorNome: string | null
  supervisorLogin: string | null
  totalUsuarios: number
  demonstracao?: boolean
}
