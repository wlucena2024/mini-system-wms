import { get, post, put } from './client'

export interface LicencasUnidade {
  unidade: string
  demonstracao: boolean
  contratadas: number
  utilizadas: number
  disponiveis: number
  precoUnitario: number | null
  compraDisponivel: boolean
}

export interface CompraLicencas {
  id: string
  unidade: string
  solicitante: string
  quantidade: number
  precoUnitario: number
  total: number
  estado: string
  linkPagamento: string | null
  criadoEm: string
}

export interface SaqueLicencas {
  id: string
  administrador: string
  destino: string
  valor: number
  estado: string
  criadoEm: string
}

interface PainelUnidade {
  licencas: LicencasUnidade
  compras: CompraLicencas[]
}

interface CaixaLicencas {
  precoUnitario: number | null
  integrado: boolean
  sandbox: boolean
  destinos: { id: string; nome: string; chaveMascarada: string }[]
  compras: CompraLicencas[]
  saques: SaqueLicencas[]
}

const OPERACAO = '/usuarios/licencas'
const ADMIN = '/admin/licencas'

export const listarLicencas = (unidadeId?: number) => get<PainelUnidade>(unidadeId === undefined ? OPERACAO : ADMIN + '/unidades/' + unidadeId)
export const salvarLimite = (unidadeId: number, contratadas: number) => put<PainelUnidade>(ADMIN + '/unidades/' + unidadeId, { contratadas })
export const comprarLicencas = (id: string, quantidade: number, precoUnitario: number) =>
  post<CompraLicencas>(OPERACAO + '/compras', { id, quantidade, precoUnitario })
export const consultarCompraLicencas = (id: string, admin: boolean) =>
  post<CompraLicencas>((admin ? ADMIN : OPERACAO) + '/compras/' + id + '/consultar')
export const listarCaixa = () => get<CaixaLicencas>(ADMIN)
export const consultarSaldo = () => get<{ disponivel: number }>(ADMIN + '/saldo')
export const alterarPrecoLicencas = (precoUnitario: number) => put<CaixaLicencas>(ADMIN + '/preco', { precoUnitario })
export const sacarCaixa = (id: string, valor: number, destino: string, senha: string) =>
  post<SaqueLicencas>(ADMIN + '/saques', { id, valor, destino, senha })
export const consultarSaque = (id: string) => post<SaqueLicencas>(ADMIN + '/saques/' + id + '/consultar')
