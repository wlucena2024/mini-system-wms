import { useAuth } from '../auth/AuthContext'
import { useQuery } from '@tanstack/react-query'
import { useSearchParams } from 'react-router-dom'
import { TablePanel } from '../components/TablePanel'
import { PaginacaoLista } from '../components/PaginacaoLista'
import { useEnvioRascunho } from '../hooks/useEnvioRascunho'
import { PageHeader } from '../components/PageHeader'
import { ChartColumn, ChevronDown, ClipboardList, Eye, Plus, Trash2, Upload } from 'lucide-react'
import { useState } from 'react'
import type { FormEvent } from 'react'
import { ApiError } from '../api/client'
import type {
  CadastroPedidoRequest,
  ImportarCsvResult,
  ModoBaixa,
  PedidoResponse,
  TipoPedido,
  Violation,
} from '../api/types'
import { SelecionarEntidade } from '../components/SelecionarEntidade'
import { Button } from '../components/Button'
import { ConfirmDialog } from '../components/ConfirmDialog'
import { ConsultaPedidoDialog } from '../components/ConsultaPedidoDialog'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { FieldError } from '../components/FieldError'
import { Modal } from '../components/Modal'
import { Spinner } from '../components/Spinner'
import { StatusBadge } from '../components/StatusBadge'
import {
  useCancelarPedido,
  useCriarPedido,
  useImportarPedidosCsv,
  usePedidos,
  useRelatorioPedidos,
} from '../hooks/usePedidos'
import { useProdutosParaPedido } from '../hooks/useConsultasOperacionais'
import { formatarMoeda } from '../utils/moeda'
import { useToast } from '../hooks/useToast'
import { obterPedido } from '../api/pedidos'
import type { ListarPedidosFiltro } from '../api/pedidos'

const MODO_BAIXA_LABEL: Record<ModoBaixa, string> = {
  RESERVA: 'Reserva',
  BAIXA_DIRETA: 'Baixa direta',
}

const TIPO_LABEL: Record<TipoPedido, string> = {
  FISICO: 'Fisico',
  VIRTUAL: 'Virtual',
}

// ---------- Formulario de criacao ----------
interface ItemForm {
  produtoId: string
  quantidade: string
}

interface FormState {
  canalOperacional?: CadastroPedidoRequest["canalOperacional"]
  tipo: TipoPedido
  cliente: string
  clienteId?: number
  plataforma: string
  numeroExterno: string
  itens: ItemForm[]
}

const EMPTY_ITEM: ItemForm = { produtoId: '', quantidade: '' }

const EMPTY_FORM: FormState = {
  tipo: 'FISICO',
  cliente: '',
  plataforma: '',
  numeroExterno: '',
  itens: [{ ...EMPTY_ITEM }],
}

// ---------- Filtros de listagem ----------
interface FiltroState {
  tipo: '' | TipoPedido
  inicio: string
  fim: string
}

const EMPTY_FILTRO: FiltroState = { tipo: '', inicio: '', fim: '' }

// ---------- Importacao CSV ----------
interface CsvFormState {
  canalOperacional?: CadastroPedidoRequest["canalOperacional"]
  tipo: TipoPedido
  cliente: string
  plataforma: string
  conteudo: string
}

const EMPTY_CSV_FORM: CsvFormState = {
  tipo: 'FISICO',
  cliente: '',
  plataforma: '',
  conteudo: '',
}

function violationsToMap(violations: Violation[]): Record<string, string> {
  const map: Record<string, string> = {}
  for (const v of violations) {
    if (!map[v.field]) {
      map[v.field] = v.message
    }
  }
  return map
}

/**
 * Extrai o ImportarCsvResult de um ApiError 422. O backend responde 422 com o
 * proprio ImportarCsvResult (erros por linha); o client guarda o corpo parseado
 * em err.body, entao o recuperamos quando ele tem o formato de resultado.
 */
function csvResultFromError(err: ApiError): ImportarCsvResult | null {
  const body = err.body as unknown
  if (
      body &&
      typeof body === 'object' &&
      'erros' in body &&
      Array.isArray((body as ImportarCsvResult).erros)
  ) {
    return body as ImportarCsvResult
  }
  return null
}

export function PedidosPage({ somenteReservas = false }: { somenteReservas?: boolean }) {
  const { showToast } = useToast()

  const [filtro, setFiltro] = useState<FiltroState>(EMPTY_FILTRO)
  const [busca, setBusca] = useState('')
  const [pagina, setPagina] = useState(0)
  const { chavePara, reiniciar } = useEnvioRascunho()
  const [pedidoConsultado, setPedidoConsultado] = useState<PedidoResponse | null>(null)
  const [params, setParams] = useSearchParams()
  const pedidoId = Number(params.get('pedido'))
  const pedidoDireto = useQuery({
    queryKey: ['pedidos', 'detalhe', pedidoId],
    queryFn: () => obterPedido(pedidoId),
    enabled: !somenteReservas && Number.isSafeInteger(pedidoId) && pedidoId > 0,
  })
  const pedidoAberto = pedidoConsultado ?? (!somenteReservas ? pedidoDireto.data : undefined)

  function fecharConsulta() {
    setPedidoConsultado(null)
    if (params.has('pedido')) {
      const atualizados = new URLSearchParams(params)
      atualizados.delete('pedido')
      setParams(atualizados, { replace: true })
    }
  }
  const listarFiltro: ListarPedidosFiltro = {
    tipo: filtro.tipo === '' ? undefined : filtro.tipo,
    inicio: filtro.inicio.trim() ? filtro.inicio.trim() : undefined,
    fim: filtro.fim.trim() ? filtro.fim.trim() : undefined,
  }

  const termo = busca.trim()
  const query = usePedidos(listarFiltro, somenteReservas, pagina, termo)
  const pedidosVisiveis = query.data?.registros ?? []
  const produtosQuery = useProdutosParaPedido(!somenteReservas)
  const criar = useCriarPedido()
  const cancelar = useCancelarPedido(somenteReservas)
  const importar = useImportarPedidosCsv()

  // Relatorio: periodo controlado por inputs, consultado sob demanda.
  const [relInicio, setRelInicio] = useState('')
  const [relFim, setRelFim] = useState('')
  const relatorioQuery = useRelatorioPedidos({
    inicio: relInicio.trim() ? relInicio.trim() : undefined,
    fim: relFim.trim() ? relFim.trim() : undefined,
  }, { enabled: !somenteReservas })

  // Modal de criacao
  const [modalOpen, setModalOpen] = useState(false)
  const { usuario } = useAuth()
  const [form, setForm] = useState<FormState>(EMPTY_FORM)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [itensError, setItensError] = useState<string | null>(null)

  // Modal de importacao CSV
  const [csvOpen, setCsvOpen] = useState(false)
  const [csvForm, setCsvForm] = useState<CsvFormState>(EMPTY_CSV_FORM)
  const [csvFieldErrors, setCsvFieldErrors] = useState<Record<string, string>>({})
  const [csvResult, setCsvResult] = useState<ImportarCsvResult | null>(null)

  // Cancelamento
  const [toCancel, setToCancel] = useState<PedidoResponse | null>(null)

  const produtosAtivos = produtosQuery.data ?? []

  // Valor estimado de cada item (valor unitario atual do produto x quantidade).
  function valorDoItem(item: ItemForm): number {
    const produto = produtosAtivos.find((p) => String(p.id) === item.produtoId)
    return (produto?.precoVenda ?? 0) * (Number(item.quantidade) || 0)
  }
  const totalForm = form.itens.reduce((soma, item) => soma + valorDoItem(item), 0)

  // ---------- Criacao ----------
  function openCreate() {
    reiniciar()
    setForm({ ...EMPTY_FORM, itens: [{ ...EMPTY_ITEM }] })
    setFieldErrors({})
    setItensError(null)
    setModalOpen(true)
  }

  function closeModal() {
    setModalOpen(false)
    setFieldErrors({})
    setItensError(null)
  }

  function updateItem(index: number, patch: Partial<ItemForm>) {
    setForm((f) => ({
      ...f,
      itens: f.itens.map((item, i) => (i === index ? { ...item, ...patch } : item)),
    }))
  }

  function addItem() {
    setForm((f) => ({ ...f, itens: [...f.itens, { ...EMPTY_ITEM }] }))
  }

  function removeItem(index: number) {
    setForm((f) => ({
      ...f,
      itens: f.itens.length > 1 ? f.itens.filter((_, i) => i !== index) : f.itens,
    }))
  }

  function handleApiError(
      err: unknown,
      fallback: string,
      setErrors: (map: Record<string, string>) => void,
  ) {
    if (err instanceof ApiError) {
      if (err.status === 422 && err.violations.length > 0) {
        setErrors(violationsToMap(err.violations))
        return
      }
      showToast(err.message, 'error')
      return
    }
    showToast(fallback, 'error')
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    setFieldErrors({})
    setItensError(null)

    const itensValidos = form.itens
        .filter((item) => item.produtoId !== '' && item.quantidade.trim() !== '')
        .map((item) => ({
          produtoId: Number(item.produtoId),
          quantidade: Number(item.quantidade),
        }))

    if (itensValidos.length === 0) {
      setItensError('Adicione ao menos um item com produto e quantidade.')
      return
    }
    if (itensValidos.some((item) => item.quantidade <= 0)) {
      setItensError('A quantidade de cada item deve ser maior que zero.')
      return
    }

    const isVirtual = form.tipo === 'VIRTUAL'
    const body: CadastroPedidoRequest = {
      tipo: form.tipo,
      canalOperacional: form.canalOperacional,
      clienteId: form.clienteId,
      cliente: form.cliente.trim() ? form.cliente.trim() : undefined,
      plataforma:
          isVirtual && form.plataforma.trim() ? form.plataforma.trim() : undefined,
      numeroExterno:
          isVirtual && form.numeroExterno.trim() ? form.numeroExterno.trim() : undefined,
      itens: itensValidos,
    }

    try {
      const pedido = await criar.mutateAsync({ body, chave: chavePara(body) })
      setPagina(0)
      showToast(
          `Pedido ${pedido.numero} criado (${STATUS_LABEL(pedido)}, ${MODO_BAIXA_LABEL[pedido.modoBaixa]}).`,
          'success',
      )
      closeModal()
    } catch (err) {
      handleApiError(err, 'O pedido ficou sem confirmação. Tente salvar novamente neste formulário.', setFieldErrors)
    }
  }

  // ---------- Importacao CSV ----------
  function openCsv() {
    setCsvForm(EMPTY_CSV_FORM)
    setCsvFieldErrors({})
    setCsvResult(null)
    setCsvOpen(true)
  }

  function closeCsv() {
    setCsvOpen(false)
    setCsvFieldErrors({})
    setCsvResult(null)
  }

  async function handleCsvSubmit(event: FormEvent) {
    event.preventDefault()
    setCsvFieldErrors({})
    setCsvResult(null)

    const conteudo = csvForm.conteudo.trim()
    if (!conteudo) {
      setCsvFieldErrors({ conteudo: 'Informe o conteudo CSV (linhas codigoProduto,quantidade).' })
      return
    }

    const isVirtual = csvForm.tipo === 'VIRTUAL'
    try {
      const result = await importar.mutateAsync({
        csvBody: conteudo,
        params: {
          tipo: csvForm.tipo,
          canalOperacional: csvForm.canalOperacional,
          cliente: csvForm.cliente.trim() ? csvForm.cliente.trim() : undefined,
          plataforma:
              isVirtual && csvForm.plataforma.trim()
                  ? csvForm.plataforma.trim()
                  : undefined,
        },
      })
      setCsvResult(result)
      if (result.sucesso) {
        showToast(`Pedido ${result.numero} importado.`, 'success')
      }
    } catch (err) {
      if (err instanceof ApiError) {
        const result = csvResultFromError(err)
        if (result) {
          setCsvResult(result)
          return
        }
        if (err.status === 422 && err.violations.length > 0) {
          setCsvFieldErrors(violationsToMap(err.violations))
          return
        }
        showToast(err.message, 'error')
        return
      }
      showToast('Nao foi possivel importar o CSV.', 'error')
    }
  }

  // ---------- Cancelamento ----------
  async function handleCancel() {
    if (!toCancel) {
      return
    }
    const alvo = toCancel
    try {
      await cancelar.mutateAsync(alvo.id)
      showToast(`Pedido ${alvo.numero} cancelado.`, 'success')
    } catch (err) {
      if (err instanceof ApiError) {
        showToast(err.message, 'error')
      } else {
        showToast('Nao foi possivel cancelar o pedido.', 'error')
      }
    } finally {
      setToCancel(null)
    }
  }

  const isVirtualForm = form.tipo === 'VIRTUAL'
  const isVirtualCsv = csvForm.tipo === 'VIRTUAL'

  return (
      <section className="page">
        <PageHeader title={somenteReservas ? 'Reservas' : 'Consultar pedidos'} icon={ClipboardList}>
          {!somenteReservas && <div className="page__actions">
            <Button
                variant="secondary"
                onClick={openCsv}
                iconLeft={<Upload size={16} aria-hidden="true" />}
            >
              Importar CSV
            </Button>
            <Button
                variant="primary"
                onClick={openCreate}
                iconLeft={<Plus size={16} aria-hidden="true" />}
            >
              Novo pedido
            </Button>
          </div>}
        </PageHeader>

        {/* ---------- Relatorio fisico vs virtual ---------- */}
        {!somenteReservas && (
          <details className="panel report-disclosure">
            <summary className="report-disclosure__summary">
              <span><ChartColumn size={18} aria-hidden="true" /> Relatório de pedidos físicos e virtuais</span>
              <ChevronDown size={18} aria-hidden="true" />
            </summary>
            <div className="report-disclosure__body">
              <div className="filters">
                <div className="field">
                  <label className="field__label" htmlFor="rel-inicio">
                    Início
                  </label>
                  <input
                      id="rel-inicio"
                      className="field__input"
                      type="date"
                      value={relInicio}
                      onChange={(e) => setRelInicio(e.target.value)}
                  />
                </div>
                <div className="field">
                  <label className="field__label" htmlFor="rel-fim">
                    Fim
                  </label>
                  <input
                      id="rel-fim"
                      className="field__input"
                      type="date"
                      value={relFim}
                      onChange={(e) => setRelFim(e.target.value)}
                  />
                </div>
              </div>

              {relatorioQuery.isLoading && <Spinner label="Carregando relatório..." />}
              {relatorioQuery.isError && (
                  <ErrorState
                      message="Não foi possível carregar o relatório."
                      onRetry={() => relatorioQuery.refetch()}
                  />
              )}
              {relatorioQuery.isSuccess && (
                  <div className="stat-grid">
                    <div className="stat-card">
                      <span className="stat-card__label">Pedidos físicos</span>
                      <span className="stat-card__value">{relatorioQuery.data.qtdFisico}</span>
                      <span className="stat-card__hint">
                    {relatorioQuery.data.totalUnidadesFisico} unidades
                  </span>
                    </div>
                    <div className="stat-card">
                      <span className="stat-card__label">Pedidos virtuais</span>
                      <span className="stat-card__value">{relatorioQuery.data.qtdVirtual}</span>
                      <span className="stat-card__hint">
                    {relatorioQuery.data.totalUnidadesVirtual} unidades
                  </span>
                    </div>
                  </div>
              )}
            </div>
          </details>
        )}

        {/* ---------- Filtros de listagem ---------- */}
        <div className="filters">
          <div className="field">
            <label className="field__label" htmlFor="filtro-busca-pedido">Buscar pedido</label>
            <input id="filtro-busca-pedido" className="field__input" type="search"
                placeholder="Número, cliente ou referência externa" value={busca}
                maxLength={160} onChange={(event) => { setBusca(event.target.value); setPagina(0) }} />
          </div>
          <div className="field">
            <label className="field__label" htmlFor="filtro-tipo">
              Tipo
            </label>
            <select
                id="filtro-tipo"
                className="field__input"
                value={filtro.tipo}
                onChange={(e) => {
                  setFiltro((f) => ({ ...f, tipo: e.target.value as FiltroState['tipo'] }))
                  setPagina(0)
                }}
            >
              <option value="">Todos</option>
              <option value="FISICO">Fisico</option>
              <option value="VIRTUAL">Virtual</option>
            </select>
          </div>
          <div className="field">
            <label className="field__label" htmlFor="filtro-inicio">
              Inicio
            </label>
            <input
                id="filtro-inicio"
                className="field__input"
                type="date"
                value={filtro.inicio}
                onChange={(e) => { setFiltro((f) => ({ ...f, inicio: e.target.value })); setPagina(0) }}
            />
          </div>
          <div className="field">
            <label className="field__label" htmlFor="filtro-fim">
              Fim
            </label>
            <input
                id="filtro-fim"
                className="field__input"
                type="date"
                value={filtro.fim}
                onChange={(e) => { setFiltro((f) => ({ ...f, fim: e.target.value })); setPagina(0) }}
            />
          </div>
        </div>

        {/* ---------- Listagem ---------- */}
        {query.isLoading && <Spinner label="Carregando pedidos..." />}

        {query.isError && (
            <ErrorState
                message="Nao foi possivel carregar os pedidos."
                onRetry={() => query.refetch()}
            />
        )}

        {query.isSuccess && pedidosVisiveis.length === 0 && (
            <EmptyState
                title={termo ? 'Nenhum pedido encontrado' : somenteReservas ? 'Nenhuma reserva ativa' : 'Nenhum pedido'}
                message={termo ? 'Confira o número do pedido, o cliente e os filtros selecionados.'
                  : somenteReservas ? 'Pedidos reservados aparecem aqui até a expedição ou o cancelamento.'
                    : 'Crie o primeiro pedido ou ajuste os filtros.'}
                action={
                  !termo && !somenteReservas && <Button
                      variant="primary"
                      onClick={openCreate}
                      iconLeft={<Plus size={16} aria-hidden="true" />}
                  >
                    Novo pedido
                  </Button>
                }
            />
        )}

        {query.isSuccess && pedidosVisiveis.length > 0 && (
            <TablePanel title={somenteReservas ? 'Pedidos com reserva ativa' : 'Pedidos registrados'} count={pedidosVisiveis.length}>
              <table className="table table--cards" role="table">
                <thead>
                <tr>
                  <th>Número</th>
                  <th>Tipo</th>
                  <th>Cliente</th>
                  <th>Data</th>
                  <th>Status</th>
                  <th>Baixa</th>
                  <th className="table__num">Valor</th>
                  <th className="table__actions-col">Ações</th>
                </tr>
                </thead>
                <tbody>
                {pedidosVisiveis.map((pedido) => (
                    <tr key={pedido.id}>
                      <td data-label="Número"><span className="table__identifier">{pedido.numero}</span></td>
                      <td data-label="Tipo">{TIPO_LABEL[pedido.tipo]}</td>
                      <td className="table__identity" data-label="Cliente">{pedido.cliente ?? '—'}</td>
                      <td data-label="Data"><time dateTime={pedido.data}>{pedido.data}</time></td>
                      <td data-label="Status">
                        <StatusBadge status={pedido.statusOperacional ?? pedido.status} />
                      </td>
                      <td data-label="Baixa">{MODO_BAIXA_LABEL[pedido.modoBaixa]}</td>
                      <td className="table__num" data-label="Valor">{formatarMoeda(pedido.valorTotal)}</td>
                      <td className="table__actions">
                        <Button variant="secondary" size="sm" className="table__action--main" iconLeft={<Eye size={16} aria-hidden="true" />}
                            onClick={() => setPedidoConsultado(pedido)} aria-label={`Consultar pedido ${pedido.numero}`}>
                          Consultar
                        </Button>
                        {pedido.status !== 'CANCELADO' && pedido.status !== 'EXPEDIDO' && (
                            <Button
                                variant="danger"
                                size="sm"
                                onClick={() => setToCancel(pedido)}
                            >
                              Cancelar
                            </Button>
                        )}
                      </td>
                    </tr>
                ))}
                </tbody>
              </table>
            </TablePanel>
        )}

        <PaginacaoLista pagina={pagina} temMais={query.data?.temMais} carregando={query.isFetching} mudar={setPagina} />

        {pedidoDireto.isLoading && <Spinner label="Carregando pedido..." />}
        {pedidoDireto.isError && <ErrorState message="Não foi possível abrir o pedido." onRetry={() => pedidoDireto.refetch()} />}
        {pedidoAberto && <ConsultaPedidoDialog pedido={pedidoAberto} onClose={fecharConsulta} />}

        {/* ---------- Modal de criacao ---------- */}
        <Modal
            open={modalOpen}
            title="Novo pedido"
            size="wide"
            onClose={closeModal}
            footer={
              <>
                <Button variant="secondary" onClick={closeModal}>
                  Cancelar
                </Button>
                <Button
                    type="submit"
                    form="pedido-form"
                    variant="primary"
                    loading={criar.isPending}
                >
                  {criar.isPending ? 'Salvando...' : 'Salvar'}
                </Button>
              </>
            }
        >
          <form id="pedido-form" className="form form--grid" onSubmit={handleSubmit} noValidate>
            <div className="field">
              <label className="field__label" htmlFor="pedido-tipo">
                Tipo *
              </label>
              <select
                  id="pedido-tipo"
                  className="field__input"
                  value={form.tipo}
                  aria-invalid={Boolean(fieldErrors.tipo)}
                  aria-describedby={fieldErrors.tipo ? 'pedido-tipo-error' : undefined}
                  onChange={(e) =>
                      setForm((f) => ({ ...f, tipo: e.target.value as TipoPedido }))
                  }
              >
                <option value="FISICO">Fisico</option>
                <option value="VIRTUAL">Virtual</option>
              </select>
              <FieldError id="pedido-tipo-error" message={fieldErrors.tipo} />
              {usuario?.armazemTipo === "LOJA" && <CanalLoja valor={form.canalOperacional} onChange={(canalOperacional) => setForm((atual) => ({ ...atual, canalOperacional }))} />}
            </div>

            <SelecionarEntidade papel="CLIENTE" selecionada={form.clienteId} nome={form.cliente}
              manual={{ id: 'pedido-cliente', onChange: (e) => setForm((f) => ({ ...f, cliente: e.target.value, clienteId: undefined })) }}
              erroManual={fieldErrors.cliente}
              onChange={(entidade) => setForm((f) => ({ ...f, clienteId: entidade?.id, cliente: entidade?.nome ?? f.cliente }))} />

            {isVirtualForm && (
                <>
                  <div className="field">
                    <label className="field__label" htmlFor="pedido-plataforma">
                      Plataforma
                    </label>
                    <input
                        id="pedido-plataforma"
                        className="field__input"
                        type="text"
                        value={form.plataforma}
                        aria-invalid={Boolean(fieldErrors.plataforma)}
                        aria-describedby={
                          fieldErrors.plataforma ? 'pedido-plataforma-error' : undefined
                        }
                        onChange={(e) =>
                            setForm((f) => ({ ...f, plataforma: e.target.value }))
                        }
                    />
                    <FieldError
                        id="pedido-plataforma-error"
                        message={fieldErrors.plataforma}
                    />
                  </div>

                  <div className="field">
                    <label className="field__label" htmlFor="pedido-numero-externo">
                      Numero externo
                    </label>
                    <input
                        id="pedido-numero-externo"
                        className="field__input"
                        type="text"
                        value={form.numeroExterno}
                        aria-invalid={Boolean(fieldErrors.numeroExterno)}
                        aria-describedby={
                          fieldErrors.numeroExterno ? 'pedido-numero-externo-error' : undefined
                        }
                        onChange={(e) =>
                            setForm((f) => ({ ...f, numeroExterno: e.target.value }))
                        }
                    />
                    <FieldError
                        id="pedido-numero-externo-error"
                        message={fieldErrors.numeroExterno}
                    />
                  </div>
                </>
            )}

            <fieldset className="items-fieldset">
              <legend className="field__label">Itens *</legend>
              <div className="item-columns" aria-hidden="true">
                <span>Produto</span>
                <span>Quantidade</span>
                <span>Subtotal</span>
              </div>
              {form.itens.map((item, index) => (
                  <div className="item-row" key={index}>
                    <select
                        className="field__input"
                        aria-label={`Produto do item ${index + 1}`}
                        value={item.produtoId}
                        onChange={(e) => updateItem(index, { produtoId: e.target.value })}
                    >
                      <option value="" disabled>
                        {produtosQuery.isLoading
                            ? 'Carregando produtos...'
                            : 'Selecione um produto'}
                      </option>
                      {produtosAtivos.map((p) => (
                          <option key={p.id} value={p.id}>
                            {p.codigo} - {p.nome}
                          </option>
                      ))}
                    </select>
                    <input
                        className="field__input item-row__qty"
                        type="number"
                        min={1}
                        aria-label={`Quantidade do item ${index + 1}`}
                        placeholder="Qtd"
                        value={item.quantidade}
                        onChange={(e) => updateItem(index, { quantidade: e.target.value })}
                    />
                    <span className="item-row__subtotal">{formatarMoeda(valorDoItem(item))}</span>
                    <button
                        type="button"
                        className="icon-btn icon-btn--danger"
                        aria-label={`Remover item ${index + 1}`}
                        disabled={form.itens.length === 1}
                        onClick={() => removeItem(index)}
                    >
                      <Trash2 size={16} aria-hidden="true" />
                    </button>
                  </div>
              ))}
              <Button
                  variant="secondary"
                  onClick={addItem}
                  iconLeft={<Plus size={16} aria-hidden="true" />}
              >
                Adicionar item
              </Button>
              <FieldError message={itensError ?? fieldErrors.itens} />
              <p className="items-total">
                Total do pedido: <strong>{formatarMoeda(totalForm)}</strong>
              </p>
              <p className="field__hint">
                O pedido usa o preço de venda do cadastro do produto.
              </p>
            </fieldset>
          </form>
        </Modal>

        {/* ---------- Modal de importacao CSV ---------- */}
        <Modal
            open={csvOpen}
            title="Importar pedidos por CSV"
            size="wide"
            onClose={closeCsv}
            footer={
              <>
                <Button variant="secondary" onClick={closeCsv}>
                  Fechar
                </Button>
                <Button
                    type="submit"
                    form="pedido-csv-form"
                    variant="primary"
                    loading={importar.isPending}
                >
                  {importar.isPending ? 'Importando...' : 'Importar'}
                </Button>
              </>
            }
        >
          <form id="pedido-csv-form" className="form" onSubmit={handleCsvSubmit} noValidate>
            <div className="field">
              <label className="field__label" htmlFor="csv-tipo">
                Tipo *
              </label>
              <select
                  id="csv-tipo"
                  className="field__input"
                  value={csvForm.tipo}
                  aria-invalid={Boolean(csvFieldErrors.tipo)}
                  aria-describedby={csvFieldErrors.tipo ? 'csv-tipo-error' : undefined}
                  onChange={(e) =>
                      setCsvForm((f) => ({ ...f, tipo: e.target.value as TipoPedido }))
                  }
              >
                <option value="FISICO">Fisico</option>
                <option value="VIRTUAL">Virtual</option>
              </select>
              <FieldError id="csv-tipo-error" message={csvFieldErrors.tipo} />
              {usuario?.armazemTipo === "LOJA" && <CanalLoja valor={csvForm.canalOperacional} onChange={(canalOperacional) => setCsvForm((atual) => ({ ...atual, canalOperacional }))} />}
            </div>

            <div className="field">
              <label className="field__label" htmlFor="csv-cliente">
                Cliente
              </label>
              <input
                  id="csv-cliente"
                  className="field__input"
                  type="text"
                  value={csvForm.cliente}
                  onChange={(e) => setCsvForm((f) => ({ ...f, cliente: e.target.value }))}
              />
            </div>

            {isVirtualCsv && (
                <div className="field">
                  <label className="field__label" htmlFor="csv-plataforma">
                    Plataforma
                  </label>
                  <input
                      id="csv-plataforma"
                      className="field__input"
                      type="text"
                      value={csvForm.plataforma}
                      onChange={(e) =>
                          setCsvForm((f) => ({ ...f, plataforma: e.target.value }))
                      }
                  />
                </div>
            )}

            <div className="field">
              <label className="field__label" htmlFor="csv-conteudo">
                Conteudo CSV *
              </label>
              <textarea
                  id="csv-conteudo"
                  className="field__input"
                  rows={6}
                  placeholder={'codigoProduto,quantidade\nPROD-1,10\nPROD-2,5'}
                  value={csvForm.conteudo}
                  aria-invalid={Boolean(csvFieldErrors.conteudo)}
                  aria-describedby={csvFieldErrors.conteudo ? 'csv-conteudo-error' : undefined}
                  onChange={(e) => setCsvForm((f) => ({ ...f, conteudo: e.target.value }))}
              />
              <FieldError id="csv-conteudo-error" message={csvFieldErrors.conteudo} />
            </div>

            {csvResult && (
                <div
                    className={`state ${csvResult.sucesso ? 'state--empty' : 'state--error'}`}
                    role="status"
                >
                  {csvResult.sucesso ? (
                      <>
                        <p className="state__title">Importacao concluida</p>
                        <p className="state__message">
                          Pedido {csvResult.numero} (id {csvResult.pedidoId}) —{' '}
                          {csvResult.linhasProcessadas} linha(s) processada(s).
                        </p>
                      </>
                  ) : (
                      <>
                        <p className="state__title">Importacao com erros</p>
                        <ul className="csv-errors">
                          {csvResult.erros.map((erro, i) => (
                              <li key={i}>
                                Linha {erro.linha}: {erro.mensagem}
                              </li>
                          ))}
                        </ul>
                      </>
                  )}
                </div>
            )}
          </form>
        </Modal>

        <ConfirmDialog
            open={toCancel !== null}
            title="Cancelar pedido"
            message={
              toCancel
                  ? `Cancelar o pedido ${toCancel.numero}? O estoque sera revertido conforme o modo de baixa.`
                  : ''
            }
            confirmLabel="Cancelar pedido"
            cancelLabel="Voltar"
            onConfirm={handleCancel}
            onCancel={() => setToCancel(null)}
        />
      </section>
  )
}

function STATUS_LABEL(pedido: PedidoResponse): string {
  const labels: Record<string, string> = {
    RESERVADO: 'Reservado',
    BAIXADO: 'Baixado',
    EXPEDIDO: 'Expedido',
    CANCELADO: 'Cancelado',
  }
  return labels[pedido.status] ?? pedido.status
}

function CanalLoja({ valor, onChange }: {
  valor: CadastroPedidoRequest["canalOperacional"]
  onChange: (valor: CadastroPedidoRequest["canalOperacional"]) => void
}) {
  return <label className="field">
    <span className="field__label">Canal de saída</span>
    <select className="field__input" value={valor ?? ""}
      onChange={(evento) => onChange((evento.target.value || undefined) as CadastroPedidoRequest["canalOperacional"])}>
      <option value="">Padrão da unidade</option>
      <option value="BALCAO">Balcão com retirada imediata</option>
      <option value="ENTREGA">Entrega com reserva</option>
    </select>
  </label>
}
