import { del, get, getComToken, post, postIdempotenteComToken } from './client'

export const estadosDevolucao = {
  SOLICITADA: 'Solicitada',
  APROVADA: 'Aprovada',
  RECUSADA: 'Recusada',
  RECEBIDA: 'Recebida em quarentena',
} as const
export type EstadoDevolucao = keyof typeof estadosDevolucao
export interface SolicitacaoDevolucao {
  id: number; pedidoId: number; pedido: string; motivo: string; estado: EstadoDevolucao; solicitadaEm: string
}
export interface PedidoPortal {
  id: number; numero: string; data: string; status: string; cargaId: number | null; estadoTransporte: string | null
  rastreio: string | null; transportadora: string | null; comprovante: boolean; recebidoPor: string | null; recebidoEm: string | null
}
export interface PainelCliente { cliente: string; pedidos: PedidoPortal[]; temMais: boolean }
export interface DetalheCliente {
  pedido: PedidoPortal
  eventos: { evento: string; em: string }[]
  itens: { produtoId: number; descricao: string; quantidade: number; disponivel: number }[]
  devolucoes: SolicitacaoDevolucao[]
}

export const PORTAL = '/portal-cliente'
const gestao = (cliente: number) => `/catalogo/dados-mestres/${cliente}/portal`
export const estadoAcessoPortal = (cliente: number) => get<{ expiraEm: string | null }>(gestao(cliente))
export const gerarAcessoPortal = (cliente: number) => post<{ caminho: string; expiraEm: string }>(gestao(cliente))
export const revogarAcessoPortal = (cliente: number) => del<void>(gestao(cliente))
export const pedidosPortal = (token: string, pagina: number, busca: string) => getComToken<PainelCliente>(PORTAL, token, { pagina, busca })
export const detalhePortal = (token: string, id: number) => getComToken<DetalheCliente>(`${PORTAL}/pedidos/${id}`, token)
export const solicitarDevolucao = (token: string, id: number, motivo: string, itens: { produtoId: number; quantidade: number }[]) =>
  postIdempotenteComToken<SolicitacaoDevolucao>(`${PORTAL}/pedidos/${id}/devolucoes`, token, { motivo, itens })
