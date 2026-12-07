import { podeGerenciarUsuarios } from '../api/authTypes'
import type { PermissaoTela, UsuarioLogado } from '../api/authTypes'

export const TELAS = [
  { permissao: 'DASHBOARD', rota: '/dashboard/pedidos', nome: 'Dashboard' },
  { permissao: 'ALERTAS', rota: '/alertas', nome: 'Central de Alertas' },
  { permissao: 'UNIDADES', rota: '/unidades', nome: 'Unidades de medida' },
  { permissao: 'PRODUTOS', rota: '/produtos', nome: 'Cadastro de produtos' },
  { permissao: 'PEDIDOS', rota: '/pedidos', nome: 'Pedidos' },
  { permissao: 'RESERVAS', rota: '/pedidos/reservas', nome: 'Reservas' },
  { permissao: 'RECEBIMENTOS', rota: '/recebimentos', nome: 'Recebimento de mercadorias' },
  { permissao: 'EXPEDICOES', rota: '/expedicoes', nome: 'Expedição' },
  { permissao: 'PORTARIA', rota: '/agenda-docas', nome: 'Agenda de docas e portaria' },
  { permissao: 'ESTOQUE', rota: '/estoque', nome: 'Estoque' },
  { permissao: 'MOVIMENTACOES', rota: '/movimentacoes', nome: 'Movimentações' },
  { permissao: 'DADOS_MESTRES', rota: '/configuracoes/dados-mestres/clientes', nome: 'Cadastro de Dados Mestres' },
  { permissao: 'ESTRATEGIAS', rota: '/estrategias', nome: 'Estratégias' },
  { permissao: 'INTEGRACOES', rota: '/configuracoes/integracoes/logs', nome: 'Logs de integração' },
] as const satisfies ReadonlyArray<{ permissao: PermissaoTela; rota: string; nome: string }>

export const TELAS_DASHBOARD = [
  { rota: '/dashboard/pedidos', nome: 'Tracking de pedidos' },
  { rota: '/dashboard/financeiro', nome: 'Financeiro' },
  { rota: '/dashboard/estoque', nome: 'Acuracidade de estoque' },
  { rota: '/dashboard/operacional', nome: 'Acompanhamento operacional' },
  { rota: '/dashboard/metas', nome: 'Metas por área' },
] as const

export const ROTA_GESTAO_USUARIOS = '/configuracoes/usuarios'
export const ROTA_INTEGRACOES = '/configuracoes/integracoes'
export const ROTA_DOCUMENTACAO_INTEGRACAO = ROTA_INTEGRACOES + '/documentacao'
export const PERMISSOES_OPERACIONAIS = [
  ...TELAS,
  { permissao: 'ESTRATEGIAS_EDITAR', nome: 'Alterar estratégias' },
] as const
export const ROTA_PORTAL_COLETOR = '/coletor'
export const ROTA_LOGIN_COLETOR = '/coletor/entrar'
export const ROTA_COLETOR_RECEBIMENTO = '/coletor/recebimento'
export const ROTA_COLETOR_INVENTARIO = '/coletor/inventario'
export const ROTA_COLETOR_ARMAZENAGEM = '/coletor/armazenagem'
export const ROTA_COLETOR_REPOSICAO = '/coletor/reposicao-interna'
export const ROTA_COLETOR_ONDAS = '/coletor/ondas'
export const ROTA_COLETOR_CARREGAMENTO = '/coletor/carregamento'
export const ROTAS_COLETORES_SAIDA = {
  separacao: '/coletor/separacao',
  checkout: '/coletor/checkout',
  expedicao: '/coletor/expedicao',
} as const

export function temPermissaoTela(usuario: UsuarioLogado | null, permissao: PermissaoTela): boolean {
  if (!usuario || usuario.perfil === 'MASTER') return false
  return usuario.permissoesTelas?.includes(permissao) ?? (usuario.perfil === 'SUPERVISOR'
    || !['ESTRATEGIAS_EDITAR', 'INTEGRACOES', 'DADOS_MESTRES', 'PORTARIA'].includes(permissao))
}

export function identificarTela(rota: string) {
  const normalizada = rota.split('?')[0].replace(/\/+$/, '') || '/'
  const dashboard = TELAS_DASHBOARD.find(({ rota }) => rota === normalizada)
  if (dashboard) return { ...dashboard, permissao: 'DASHBOARD' } as const
  if (normalizada === '/dashboard') return { permissao: 'DASHBOARD', rota: normalizada, nome: 'Dashboard' } as const
  if (normalizada === ROTA_DOCUMENTACAO_INTEGRACAO) {
    return { permissao: 'INTEGRACOES', rota: normalizada, nome: 'Documentação da API' } as const
  }
  if (normalizada === '/cargas' || normalizada === ROTA_COLETOR_CARREGAMENTO) {
    return { permissao: 'EXPEDICOES', rota: normalizada, nome: 'Cargas e entregas' } as const
  }
  if (normalizada === '/fila-operacional') {
    return { permissao: 'EXPEDICOES', rota: normalizada, nome: 'Fila operacional' } as const
  }
  if (normalizada === '/fila-operacional/ondas' || normalizada === ROTA_COLETOR_ONDAS) {
    return { permissao: 'EXPEDICOES', rota: normalizada, nome: 'Ondas de separação' } as const
  }
  if (normalizada === '/estoque/armazenagem' || normalizada === ROTA_COLETOR_ARMAZENAGEM) {
    return { permissao: 'ESTOQUE', rota: normalizada, nome: 'Armazenagem' } as const
  }
  if (normalizada === '/estoque/reposicao-interna' || normalizada === ROTA_COLETOR_REPOSICAO) {
    return { permissao: 'ESTOQUE', rota: normalizada, nome: 'Reposição interna' } as const
  }
  if (normalizada === '/estoque/conciliacao') {
    return { permissao: 'ESTOQUE', rota: normalizada, nome: 'Conciliação de estoque' } as const
  }
  if (normalizada === '/estoque/transferencias') {
    return { permissao: 'ESTOQUE', rota: normalizada, nome: 'Transferências' } as const
  }
  if (normalizada === '/estoque/retornos') {
    return { permissao: 'ESTOQUE', rota: normalizada, nome: 'Devoluções e avarias' } as const
  }
  if (normalizada === '/estoque/lotes/rastreabilidade') {
    return { permissao: 'ESTOQUE', rota: normalizada, nome: 'Rastreabilidade de lotes' } as const
  }
  if (normalizada === '/estoque/enderecos' || normalizada === '/estoque/lotes') {
    return { permissao: 'ESTOQUE', rota: normalizada, nome: 'Endereçamento' } as const
  }
  if (normalizada === '/estoque/inventario/ciclos' || normalizada === '/estoque/reposicao') {
    return { permissao: 'ESTOQUE', rota: normalizada,
      nome: normalizada.endsWith('/ciclos') ? 'Inventário cíclico' : 'Reposição de estoque' } as const
  }
  if (normalizada === '/estoque/inventario' || normalizada === ROTA_COLETOR_INVENTARIO) {
    return { permissao: 'ESTOQUE', rota: normalizada, nome: 'Inventário' } as const
  }
  if (normalizada.startsWith('/configuracoes/dados-mestres/')) {
    return { permissao: 'DADOS_MESTRES', rota: normalizada, nome: 'Cadastro de Dados Mestres' } as const
  }
  if (normalizada === ROTA_INTEGRACOES) {
    return { permissao: 'INTEGRACOES', rota: normalizada, nome: 'Configurações de integração' } as const
  }
  if (normalizada === '/recebimentos/previsoes') {
    return { permissao: 'RECEBIMENTOS', rota: normalizada, nome: 'Recebimentos previstos' } as const
  }
  if (normalizada === ROTA_COLETOR_RECEBIMENTO) {
    return { permissao: 'RECEBIMENTOS', rota: ROTA_COLETOR_RECEBIMENTO, nome: 'Coletor de recebimento' } as const
  }
  if (normalizada === ROTAS_COLETORES_SAIDA.checkout) {
    return { permissao: 'EXPEDICOES', rota: normalizada, nome: 'Checkout de volumes' } as const
  }
  if (normalizada === ROTAS_COLETORES_SAIDA.separacao || normalizada === ROTAS_COLETORES_SAIDA.expedicao) {
    return {
      permissao: 'EXPEDICOES', rota: normalizada,
      nome: normalizada === ROTAS_COLETORES_SAIDA.separacao ? 'Coletor de separação' : 'Coletor de expedição',
    } as const
  }
  return TELAS.find((tela) => tela.rota === normalizada)
}

export function podeAcessarRota(usuario: UsuarioLogado | null, rota: string): boolean {
  const normalizada = rota.replace(/\/+$/, '') || '/'
  if (normalizada === '/configuracoes/menus') return usuario?.perfil === 'SUPERVISOR'
  if (normalizada === '/demonstracao') return usuario?.demonstracao === true
  if (normalizada === '/estoque/conciliacao') return usuario?.perfil === 'SUPERVISOR' && temPermissaoTela(usuario, 'ESTOQUE')
  if (normalizada === ROTA_GESTAO_USUARIOS) return podeGerenciarUsuarios(usuario)
  if (normalizada === ROTA_INTEGRACOES) {
    return usuario?.perfil === 'SUPERVISOR' && temPermissaoTela(usuario, 'INTEGRACOES')
  }
  const tela = identificarTela(normalizada)
  return tela !== undefined && temPermissaoTela(usuario, tela.permissao)
}

export function primeiraRota(usuario: UsuarioLogado | null): string | undefined {
  return TELAS.find(({ permissao }) => temPermissaoTela(usuario, permissao))?.rota
    ?? (podeGerenciarUsuarios(usuario) ? ROTA_GESTAO_USUARIOS : undefined)
}
