import { del, get, post, put } from './client'

export const ESCOPOS_INTEGRACAO = {
  PEDIDOS: 'Criar, consultar e confirmar pedidos',
  RECEBIMENTOS: 'Criar, consultar e confirmar recebimentos',
  FATURAMENTO: 'Registrar NF-e antes da expedição',
  ESTOQUE_LEITURA: 'Consultar estoque, inventário e movimentações',
  ESTOQUE_AJUSTE: 'Contar, aprovar e ajustar o estoque',
  EXPEDICAO: 'Criar, consultar e confirmar expedições',
  RASTREIO: 'Enviar eventos de rastreio da transportadora',
  DADOS_MESTRES_LEITURA: 'Consultar clientes, fornecedores e transportadoras',
  DADOS_MESTRES_ESCRITA: 'Cadastrar e atualizar dados mestres',
} as const

export const EVENTOS_INTEGRACAO = {
  PEDIDO_CRIADO: 'Pedido criado',
  PEDIDO_CONFIRMADO: 'Pedido confirmado',
  RECEBIMENTO_CRIADO: 'Recebimento criado',
  RECEBIMENTO_CONFIRMADO: 'Recebimento confirmado',
  FATURAMENTO_REGISTRADO: 'Faturamento registrado',
  EXPEDICAO_CRIADA: 'Expedição criada',
  EXPEDICAO_CONFIRMADA: 'Expedição confirmada',
  INVENTARIO_CONTADO: 'Contagem registrada',
  ESTOQUE_AJUSTADO: 'Estoque ajustado',
  MOVIMENTACAO_ESTOQUE: 'Movimentação de estoque',
} as const

export type EscopoIntegracao = keyof typeof ESCOPOS_INTEGRACAO
export type EventoIntegracao = keyof typeof EVENTOS_INTEGRACAO
export type DirecaoIntegracao = 'ENTRADA' | 'SAIDA'
export type AutenticacaoIntegracao = 'NENHUMA' | 'BASIC' | 'BEARER'
export type MetodoIntegracao = 'POST' | 'PUT' | 'PATCH'

export interface CredencialIntegracao {
  id: string
  nome: string
  escopos: EscopoIntegracao[]
  criadoEm: string
  revogadoEm: string | null
  transportadoraId: number | null
}

export interface DestinoIntegracao {
  id: number
  nome: string
  url: string
  metodo: MetodoIntegracao
  contentType: string
  autenticacao: AutenticacaoIntegracao
  usuario: string | null
  segredoConfigurado: boolean
  eventos: EventoIntegracao[]
  ativo: boolean
}

export type DestinoIntegracaoRequest = Omit<DestinoIntegracao, 'id' | 'segredoConfigurado'> & { segredo?: string }

export interface LogIntegracao {
  id: number
  criadoEm: string
  direcao: DirecaoIntegracao
  integracao: string
  evento: string
  metodo: string
  endpoint: string
  status: number
  tentativa: number | null
  entregaId: number | null
  duracaoMs: number
  payload: string | null
  resposta: string | null
}

const BASE = '/integracoes'
export const listarDestinos = () => get<DestinoIntegracao[]>(BASE + '/destinos')
export const listarCredenciais = () => get<CredencialIntegracao[]>(BASE + '/credenciais')
export const listarTransportadorasIntegracao = (busca: string) =>
  get<{ id: number; nome: string }[]>(BASE + '/transportadoras', { busca })
export const salvarDestino = (id: number | undefined, dados: DestinoIntegracaoRequest) => id === undefined
  ? post<DestinoIntegracao>(BASE + '/destinos', dados)
  : put<DestinoIntegracao>(BASE + '/destinos/' + id, dados)
export const excluirDestino = (id: number) => del<void>(BASE + '/destinos/' + id)
export const criarCredencial = (nome: string, escopos: EscopoIntegracao[], transportadoraId?: number) =>
  post<{ credencial: CredencialIntegracao; token: string }>(BASE + '/credenciais', { nome, escopos, transportadoraId })
export const editarCredencial = (id: string, nome: string, escopos: EscopoIntegracao[], transportadoraId?: number) =>
  put<CredencialIntegracao>(BASE + '/credenciais/' + id, { nome, escopos, transportadoraId })
export const revogarCredencial = (id: string) => post<void>(BASE + '/credenciais/' + id + '/revogar')
export const listarLogs = (pagina: number, direcao?: DirecaoIntegracao) =>
  get<LogIntegracao[]>(BASE + '/logs', { pagina, direcao })
export const buscarLog = (id: number) => get<LogIntegracao>(BASE + '/logs/' + id)
