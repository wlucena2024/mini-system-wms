// Tipos espelhando frontend-contract.md (fonte da verdade dos endpoints/DTOs).

// ---------- Enums ----------
export type TipoPedido = 'FISICO' | 'VIRTUAL'
export type StatusPedido = 'RESERVADO' | 'BAIXADO' | 'EXPEDIDO' | 'CANCELADO'
export type StatusOperacionalPedido = StatusPedido | 'SEPARADO' | 'CONFERIDO'
export type StatusRecebimento = 'RASCUNHO' | 'CONFIRMADO' | 'CANCELADO'
export type StatusExpedicao = 'PENDENTE' | 'EXPEDIDO' | 'CANCELADO'
export type ModoBaixa = 'RESERVA' | 'BAIXA_DIRETA'
export type TipoMovimentacao = 'ENTRADA' | 'SAIDA' | 'RESERVA' | 'LIBERACAO_RESERVA'
  | 'ESTORNO_RECEBIMENTO' | 'ESTORNO_EXPEDICAO'

// ---------- Erro uniforme ----------
export interface Violation {
  field: string
  message: string
}

export interface ErrorResponse {
  status: number
  error?: string
  message: string
  timestamp: string
  path?: string
  violations?: Violation[]
}

// ---------- Unidades de Medida ----------
export interface UnidadeResponse {
  id: number
  sigla: string
  descricao: string | null
  ativo: boolean
}

export interface CadastroUnidadeRequest {
  sigla: string
  descricao?: string
  ativo?: boolean
}

// ---------- Produtos ----------
export interface ProdutoResponse {
  id: number
  codigo: string
  ean13: string | null
  nome: string
  descricao: string | null
  unidadeMedidaId: number
  unidadeSigla: string
  embalagens: ProdutoEmbalagemResponse[]
  controlaLote?: boolean
  estoqueMinimo: number | null
  saldoFisico: number
  saldoReservado: number
  saldoDisponivel: number
  precoVenda: number
  custoMedioUnitario: number | null
  valorEstoque: number | null
  ativo: boolean
}

export interface CadastroProdutoRequest {
  codigo: string
  ean13?: string
  embalagens?: {
    unidadeMedidaId: number
    ean13: string
    codigoInterno?: boolean
    fatorConversao: number
    palete: ComposicaoPalete | null
  }[]
  nome: string
  descricao?: string
  unidadeMedidaId: number
  controlaLote?: boolean
  estoqueMinimo?: number | null
  /** Opcional: ausente/null mantem o valor atual. */
  precoVenda?: number | null
}

export interface ComposicaoPalete {
  unidadeComponenteId: number
  lastro: number
  camadas: number
  alturaCm: number | null
}

export interface ProdutoEmbalagemResponse {
  unidadeMedidaId: number
  sigla: string
  ean13: string
  codigoInterno: boolean
  quantidadeNaBase: number
  fatorConversao: number
  base: boolean
  palete: ComposicaoPalete | null
}

// ---------- Recebimentos ----------
export interface RecebimentoItemResponse {
  codigoLote?: string | null
  validade?: string | null
  id: number
  produtoId: number
  produtoCodigo: string
  produtoNome: string
  ean13: string | null
  quantidadeConferida: number
  unidadeSigla: string
  embalagens: ProdutoEmbalagemResponse[]
  quantidade: number
  quantidadeRecebida?: number | null
  custoUnitario: number | null
  valorTotal: number
}

export interface RecebimentoResponse {
  conferenciaObrigatoria?: boolean | null
  id: number
  fornecedor: string | null
  fornecedorId?: number | null
  previsaoId?: number | null
  notaFiscal: string | null
  motivoDivergencia?: string | null
  divergenciaAprovadaPor?: string | null
  data: string
  status: StatusRecebimento
  valorTotal: number
  itens: RecebimentoItemResponse[]
}

export interface CadastroRecebimentoItemRequest {
  codigoLote?: string
  validade?: string
  produtoId: number
  quantidade: number
  /** Custo da nota fiscal por unidade base (R$). */
  custoUnitario?: number
}

export interface CadastroRecebimentoRequest {
  fornecedor?: string
  fornecedorId?: number
  previsaoId?: number
  notaFiscal?: string
  data?: string
  itens: CadastroRecebimentoItemRequest[]
}

// ---------- Pedidos ----------
export interface PedidoItemResponse {
  id: number
  produtoId: number
  produtoCodigo: string
  quantidade: number
  quantidadeSolicitada?: number | null
  valorUnitario: number
  valorTotal: number
}

export interface PedidoResponse {
  id: number
  numero: string
  tipo: TipoPedido
  plataforma: string | null
  numeroExterno: string | null
  cliente: string | null
  clienteId?: number | null
  data: string
  status: StatusPedido
  statusOperacional: StatusOperacionalPedido
  canalOperacional?: 'BALCAO' | 'ENTREGA' | null
  confirmadoIntegracaoEm?: string | null
  modoBaixa: ModoBaixa
  valorTotal: number
  itens: PedidoItemResponse[]
}

export interface CadastroPedidoItemRequest {
  produtoId: number
  quantidade: number
}

export interface CadastroPedidoRequest {
  canalOperacional?: 'BALCAO' | 'ENTREGA'
  tipo: TipoPedido
  cliente?: string
  clienteId?: number
  plataforma?: string
  numeroExterno?: string
  itens: CadastroPedidoItemRequest[]
}

export interface RelatorioPedidoResponse {
  qtdFisico: number
  totalUnidadesFisico: number
  qtdVirtual: number
  totalUnidadesVirtual: number
  inicio: string | null
  fim: string | null
}

export interface ImportarCsvErro {
  linha: number
  mensagem: string
}

export interface ImportarCsvResult {
  sucesso: boolean
  pedidoId: number | null
  numero: string | null
  linhasProcessadas: number
  erros: ImportarCsvErro[]
}

// ---------- Expedições ----------
export interface ExpedicaoResponse {
  fluxoSaida?: FluxoSaida | null
  id: number
  pedidoId: number
  pedidoNumero: string
  data: string
  status: StatusExpedicao
  transportadora: string | null
  transportadoraId?: number | null
  observacao: string | null
  pedidoSeparado: boolean
  checkoutConcluido: boolean
  faturamento?: FaturamentoRequest & { registradoEm: string } | null
}

export interface FaturamentoRequest {
  numero: string
  serie: string
  chaveAcesso: string
}

export interface CadastroExpedicaoRequest {
  pedidoId: number
  transportadora?: string
  transportadoraId?: number
  observacao?: string
}

export type EdicaoExpedicaoRequest = Omit<CadastroExpedicaoRequest, 'pedidoId'>

// ---------- Estratégias ----------
export interface EstrategiaEstoqueDto {
  estoqueMinimoPadrao: number
  alertaBaixoEstoqueAtivo: boolean
}

export interface EstrategiaPedidoDto {
  modoBaixa: ModoBaixa
  prefixoFisico: string
  prefixoVirtual: string
  numeroInicialFisico: number
  numeroInicialVirtual: number
  incremento: number
  numeracaoAutomaticaAtiva: boolean
  diasSemanaDashboard?: number
  prazoExpedicaoDashboard?: number
}

export interface EstrategiaRecebimentoDto {
  autoConfirmar: boolean
  coletorAtivo: boolean
}

export type FluxoSaida = 'BALCAO' | 'CONFERENCIA_ITEM' | 'CHECKOUT_VOLUMES'

export interface EstrategiaExpedicaoDto {
  fluxoSaida?: FluxoSaida
  observacoes: string
  coletoresAtivos: boolean
  checkoutAtivo: boolean
}

// ---------- Alertas ----------
export interface AlertaResponse {
  id: number
  produtoId: number
  produtoCodigo: string
  produtoNome: string
  saldoNoMomento: number
  estoqueMinimo: number
  dataHora: string
  lido: boolean
}

export interface ProdutoBaixoEstoqueResponse {
  produtoId: number
  codigo: string
  nome: string
  saldoFisico: number
  saldoReservado: number
  saldoDisponivel: number
  estoqueMinimo: number
}

// ---------- Movimentações (log de estoque) ----------
export interface MovimentacaoResponse {
  id: number
  transacaoId: string
  produtoId: number
  produtoCodigo: string
  produtoNome: string
  tipo: TipoMovimentacao
  quantidade: number
  dataHora: string
  origemTipo: string | null
  origemId: number | null
  origemNumero: string | null
  observacao: string | null
}

// ---------- Financeiro ----------
export interface ResumoFinanceiroResponse {
  /** Recebimentos confirmados no periodo (R$). */
  entradas: number
  vendasFisico: number
  vendasVirtual: number
  /** Pedidos efetivos no periodo (R$). */
  vendas: number
  /** entradas + vendas (R$). */
  totalMovimentado: number
  inicio: string
  fim: string
}
