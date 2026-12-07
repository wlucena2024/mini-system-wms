import { TablePanel } from '../components/TablePanel'
import { useEnvioRascunho } from '../hooks/useEnvioRascunho'
import { PageHeader } from '../components/PageHeader'
import { FileText, PackageCheck, Pencil, Plus, RotateCcw, ScanBarcode, Trash2 } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { ROTA_COLETOR_RECEBIMENTO } from '../auth/permissoesTelas'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { obterPrevisao, previsaoDisponivel, previsoesKey } from '../api/previsoesRecebimento'
import { SelecionarPrevisaoRecebimento } from '../components/SelecionarPrevisaoRecebimento'
import { reabrirRecebimento } from '../api/recebimentos'
import { ReabrirDocumentoDialog } from '../components/ReabrirDocumentoDialog'
import { RecebimentoReport } from '../components/RecebimentoReport'
import { RecebimentoDivergenciaDialog } from '../components/RecebimentoDivergenciaDialog'
import { useAuth } from '../auth/AuthContext'
import type { FormEvent } from 'react'
import { ApiError, post } from '../api/client'
import type {
  CadastroRecebimentoRequest,
  RecebimentoResponse,
  Violation,
} from '../api/types'
import { SelecionarEntidade } from '../components/SelecionarEntidade'
import { Button } from '../components/Button'
import { ConfirmDialog } from '../components/ConfirmDialog'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { FieldError } from '../components/FieldError'
import { Modal } from '../components/Modal'
import { Spinner } from '../components/Spinner'
import { StatusBadge } from '../components/StatusBadge'
import { useProdutosParaRecebimento } from '../hooks/useConsultasOperacionais'
import {
  useCancelarRecebimento,
  useConfirmarRecebimento,
  useCriarRecebimento,
  useEditarRecebimento,
  invalidarRecebimentos,
  useRecebimentos,
  useStatusColetor,
} from '../hooks/useRecebimentos'
import { useToast } from '../hooks/useToast'
import { formatarMoeda, paraNumero } from '../utils/moeda'
import { formatarDataIso } from '../utils/semana'
import '../styles/recebimentos.css'

interface ItemForm {
  codigoLote: string
  validade: string
  produtoId: string
  quantidade: string
  custoUnitario: string
  informacaoNfe?: string
}

interface PreviaNfe {
  chave: string
  data: string
  fornecedor: string
  fornecedorId: number | null
  itens: {
    produtoId: number | null
    codigoNota: string
    descricao: string
    gtin: string | null
    quantidade: number
    custoUnitario: number
    codigoLote: string | null
    validade: string | null
  }[]
}

interface FormState {
  fornecedor: string
  fornecedorId?: number
  previsaoId?: number
  notaFiscal: string
  data: string
  itens: ItemForm[]
}

const EMPTY_ITEM: ItemForm = { produtoId: '', quantidade: '', custoUnitario: '', codigoLote: '', validade: '' }

const EMPTY_FORM: FormState = {
  fornecedor: '',
  notaFiscal: '',
  data: '',
  itens: [{ ...EMPTY_ITEM }],
}

type PendingAction = {
  kind: 'confirmar' | 'cancelar'
  recebimento: RecebimentoResponse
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

export function RecebimentosPage() {
  const { showToast } = useToast()
  const query = useRecebimentos()
  const coletorAtivo = useStatusColetor().data?.ativo
  const navigate = useNavigate()
  const [params, setParams] = useSearchParams()
  const abrirComPrevisao = Number(params.get('previsao'))
  const previsaoInicial = useQuery({ queryKey: [...previsoesKey, 'detalhe', abrirComPrevisao],
    enabled: Number.isSafeInteger(abrirComPrevisao) && abrirComPrevisao > 0,
    queryFn: () => obterPrevisao(abrirComPrevisao) })
  const produtosQuery = useProdutosParaRecebimento()
  const criar = useCriarRecebimento()
  const { chavePara, reiniciar } = useEnvioRascunho()
  const editar = useEditarRecebimento()
  const queryClient = useQueryClient()
  const { usuario } = useAuth()
  const [divergencia, setDivergencia] = useState<RecebimentoResponse | null>(null)
  const confirmar = useConfirmarRecebimento()
  const cancelar = useCancelarRecebimento()

  const [editing, setEditing] = useState<RecebimentoResponse | null>(null)
  const [reopening, setReopening] = useState<RecebimentoResponse | null>(null)
  const [report, setReport] = useState<RecebimentoResponse | null>(null)
  const [modalOpen, setModalOpen] = useState(false)
  const [form, setForm] = useState<FormState>(EMPTY_FORM)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [itensError, setItensError] = useState<string | null>(null)
  const [pending, setPending] = useState<PendingAction | null>(null)
  const [importandoNfe, setImportandoNfe] = useState(false)
  const [lendoNfe, setLendoNfe] = useState(false)
  const [erroNfe, setErroNfe] = useState<string>()

  useEffect(() => {
    if (abrirComPrevisao <= 0 || (!previsaoInicial.data && !previsaoInicial.error)) return
    const previsao = previsaoInicial.data?.previsao
    if (previsao && previsaoDisponivel(previsao)) {
      reiniciar()
      setEditing(null)
      setForm({ ...EMPTY_FORM, previsaoId: previsao.id, fornecedorId: previsao.fornecedorId, fornecedor: previsao.fornecedor })
      setFieldErrors({})
      setItensError(null)
      setModalOpen(true)
    } else {
      showToast(previsaoInicial.error?.message ?? 'A previsão está encerrada ou cancelada.', 'error')
    }
    setParams((atuais) => {
      const proximos = new URLSearchParams(atuais)
      proximos.delete('previsao')
      return proximos
    }, { replace: true })
  }, [abrirComPrevisao, previsaoInicial.data, previsaoInicial.error, reiniciar, setParams, showToast])

  const produtosSelecionaveis = new Map((produtosQuery.data ?? []).map((produto) => [produto.id, produto]))
  for (const item of editing?.itens ?? []) {
    if (!produtosSelecionaveis.has(item.produtoId)) {
      produtosSelecionaveis.set(item.produtoId, {
        id: item.produtoId,
        controlaLote: Boolean(item.codigoLote),
        nome: item.produtoNome,
        codigo: item.produtoCodigo,
      })
    }
  }

  // Total da nota em edicao (quantidade x valor unitario de cada item).
  const totalForm = form.itens.reduce(
      (soma, item) => soma + (Number(item.quantidade) || 0) * (paraNumero(item.custoUnitario) ?? 0),
      0,
  )

  function openCreate() {
    reiniciar()
    setEditing(null)
    setForm(EMPTY_FORM)
    setFieldErrors({})
    setItensError(null)
    setModalOpen(true)
  }

  async function carregarNfe(arquivo: File | undefined) {
    if (!arquivo || lendoNfe) return
    setErroNfe(undefined)
    if (arquivo.size > 1024 * 1024) {
      setErroNfe('Selecione um arquivo XML de até 1 MB.')
      return
    }
    setLendoNfe(true)
    try {
      const previa = await post<PreviaNfe>('/recebimentos/importar-nfe', { xml: await arquivo.text() })
      openCreate()
      setForm({
        fornecedor: previa.fornecedor,
        fornecedorId: previa.fornecedorId ?? undefined,
        notaFiscal: previa.chave,
        data: previa.data,
        itens: previa.itens.map((item) => ({
          produtoId: item.produtoId?.toString() ?? '',
          quantidade: String(item.quantidade),
          custoUnitario: String(item.custoUnitario),
          codigoLote: item.codigoLote ?? '',
          validade: item.validade ?? '',
          informacaoNfe: [item.codigoNota, item.descricao, item.gtin].filter(Boolean).join(' · '),
        })),
      })
      setImportandoNfe(false)
    } catch (erro) {
      setErroNfe(erro instanceof Error ? erro.message : 'Não foi possível ler a NF-e.')
    } finally {
      setLendoNfe(false)
    }
  }

  function openEdit(recebimento: RecebimentoResponse) {
    setEditing(recebimento)
    setForm({
      fornecedor: recebimento.fornecedor ?? '',
      fornecedorId: recebimento.fornecedorId ?? undefined,
      previsaoId: recebimento.previsaoId ?? undefined,
      notaFiscal: recebimento.notaFiscal ?? '',
      data: recebimento.data,
      itens: recebimento.itens.map((item) => ({
        produtoId: String(item.produtoId),
        codigoLote: item.codigoLote ?? '',
        validade: item.validade ?? '',
        quantidade: String(item.quantidade),
        custoUnitario: String(item.custoUnitario ?? '').replace('.', ','),
      })),
    })
    setFieldErrors({})
    setItensError(null)
    setModalOpen(true)
  }

  function closeModal() {
    setEditing(null)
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

  function handleApiError(err: unknown, fallback: string) {
    if (err instanceof ApiError) {
      if (err.status === 422 && err.violations.length > 0) {
        setFieldErrors(violationsToMap(err.violations))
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

    if (form.notaFiscal.trim() && !form.fornecedor.trim()) {
      setFieldErrors({ fornecedor: 'Informe o fornecedor da nota fiscal.' })
      return
    }

    const itensPreenchidos = form.itens.filter((item) =>
      item.produtoId !== '' || item.quantidade.trim() !== '' || item.custoUnitario.trim() !== '')
    if (itensPreenchidos.length === 0 || itensPreenchidos.some((item) => item.produtoId === '')) {
      setItensError('Selecione o produto de cada item preenchido.')
      return
    }

    const itensValidos = itensPreenchidos
        .map((item) => ({
          produtoId: Number(item.produtoId),
          codigoLote: item.codigoLote.trim(),
          validade: item.validade,
          quantidade: Number(item.quantidade),
          custoUnitario: paraNumero(item.custoUnitario),
        }))

    if (itensValidos.some((item) => !Number.isInteger(item.quantidade) || item.quantidade <= 0)) {
      setItensError('Informe uma quantidade inteira e maior que zero para cada item.')
      return
    }
    if (itensValidos.some((item) => item.custoUnitario === null || item.custoUnitario < 0)) {
      setItensError('Informe o custo unitário (R$) de cada item da nota.')
      return
    }

    const body: CadastroRecebimentoRequest = {
      fornecedorId: form.fornecedorId,
      previsaoId: form.previsaoId,
      fornecedor: form.fornecedor.trim() ? form.fornecedor.trim() : undefined,
      notaFiscal: form.notaFiscal.trim(),
      data: form.data.trim() ? form.data.trim() : undefined,
      itens: itensValidos.map((item) => ({
        produtoId: item.produtoId,
        codigoLote: item.codigoLote || undefined,
        validade: item.validade || undefined,
        quantidade: item.quantidade,
        custoUnitario: item.custoUnitario ?? 0,
      })),
    }

    try {
      if (editing) {
        await editar.mutateAsync({ id: editing.id, body })
        showToast('Recebimento atualizado. Confirme para lançar o estoque.', 'success')
      } else {
        await criar.mutateAsync({ body, chave: chavePara(body) })
        showToast('Recebimento criado.', 'success')
      }
      closeModal()
    } catch (err) {
      handleApiError(err, editing ? 'Não foi possível salvar o recebimento.'
        : 'O recebimento ficou sem confirmação. Tente salvar novamente neste formulário.')
    }
  }

  async function handleConfirmAction() {
    if (!pending) {
      return
    }
    const { kind, recebimento } = pending
    try {
      if (kind === 'confirmar') {
        await confirmar.mutateAsync(recebimento.id)
        showToast('Recebimento confirmado.', 'success')
      } else {
        await cancelar.mutateAsync(recebimento.id)
        showToast('Recebimento cancelado.', 'success')
      }
    } catch (err) {
      if (err instanceof ApiError) {
        showToast(err.message, 'error')
      } else {
        showToast('Nao foi possivel concluir a acao.', 'error')
      }
    } finally {
      setPending(null)
    }
  }

  return (
      <section className="page">
        <PageHeader title="Recebimentos" icon={PackageCheck}>
          <div className="page__actions recebimentos-cabecalho-acoes">
            {coletorAtivo && (
              <Button variant="secondary" onClick={() => navigate(ROTA_COLETOR_RECEBIMENTO)}
                  iconLeft={<ScanBarcode size={16} aria-hidden="true" />}>
                Coletor virtual
              </Button>
            )}
            <Button variant="secondary" onClick={() => { setErroNfe(undefined); setImportandoNfe(true) }}
              iconLeft={<FileText size={16} aria-hidden="true" />}>Importar XML da NF-e</Button>
            <Button onClick={openCreate} iconLeft={<Plus size={16} aria-hidden="true" />}>
              Novo recebimento
            </Button>
          </div>
        </PageHeader>

        {importandoNfe && <Modal open title="Importar XML da NF-e"
          onClose={() => { if (!lendoNfe) setImportandoNfe(false) }}>
          <p>Selecione a nota para preencher um rascunho. Revise os produtos, as quantidades e os custos na unidade base antes de salvar.</p>
          <label className="field">
            <span className="field__label">Arquivo XML</span>
            <input className="field__input" type="file" accept=".xml,text/xml,application/xml" disabled={lendoNfe}
              onChange={(evento) => void carregarNfe(evento.target.files?.[0])} />
          </label>
          {lendoNfe && <p role="status">Lendo nota fiscal…</p>}
          {erroNfe && <p role="alert" className="field-error">{erroNfe}</p>}
        </Modal>}

        {query.isLoading && <Spinner label="Carregando recebimentos..." />}

        {query.isError && (
            <ErrorState
                message="Nao foi possivel carregar os recebimentos."
                onRetry={() => query.refetch()}
            />
        )}

        {query.isSuccess && query.data.length === 0 && (
            <EmptyState
                title="Nenhum recebimento"
                message="Cadastre o primeiro recebimento."
                action={
                  <Button
                      variant="primary"
                      onClick={openCreate}
                      iconLeft={<Plus size={16} aria-hidden="true" />}
                  >
                    Novo recebimento
                  </Button>
                }
            />
        )}

        {query.isSuccess && query.data.length > 0 && (
          <div className="recebimentos-registros">
            <TablePanel title="Recebimentos registrados" count={query.data.length}>
              <table className="table recebimentos-tabela" role="table">
                <thead>
                <tr>
                  <th scope="col" className="table__num" aria-label="Recebimento">#</th>
                  <th scope="col">Nota fiscal</th>
                  <th scope="col">Fornecedor</th>
                  <th scope="col">Data</th>
                  <th scope="col" className="table__num">Itens</th>
                  <th scope="col" className="table__num">Valor total</th>
                  <th scope="col">Status</th>
                  <th scope="col" className="table__actions-col">Ações</th>
                </tr>
                </thead>
                <tbody>
                {query.data.map((recebimento) => (
                    <tr key={recebimento.id}>
                      <td className="table__num recebimentos-tabela__id" data-label="Recebimento"><span className="table__identifier">{recebimento.id}</span></td>
                      <td className="recebimentos-tabela__nota" data-label="Nota fiscal">{recebimento.notaFiscal || '—'}</td>
                      <td className="recebimentos-tabela__fornecedor" data-label="Fornecedor">
                        <span className="table__identity">{recebimento.fornecedor || '—'}</span>
                        {recebimento.previsaoId && <Link className="cell-sub"
                          to={'/recebimentos/previsoes?id=' + recebimento.previsaoId}>Previsão #{recebimento.previsaoId}</Link>}
                      </td>
                      <td className="recebimentos-tabela__data" data-label="Data">
                        <time dateTime={recebimento.data}>{formatarDataIso(recebimento.data)}</time>
                      </td>
                      <td className="table__num" data-label="Itens">{recebimento.itens.length}</td>
                      <td className="table__num" data-label="Valor total">{formatarMoeda(recebimento.valorTotal)}</td>
                      <td className="recebimentos-tabela__status" data-label="Status">
                        <StatusBadge status={recebimento.status} />
                      </td>
                      <td className="recebimentos-tabela__acoes">
                        <div className="recebimentos-acoes">
                          {recebimento.status === 'CONFIRMADO' && (
                            <>
                              <Button variant="secondary" size="sm" className="table__action--main" iconLeft={<FileText size={16} aria-hidden="true" />}
                                  onClick={() => setReport(recebimento)}>
                                Relatório
                              </Button>
                              <Button variant="secondary" size="sm" iconLeft={<RotateCcw size={16} aria-hidden="true" />}
                                  onClick={() => setReopening(recebimento)}>
                                Reabrir
                              </Button>
                            </>
                          )}
                          {recebimento.status === 'CANCELADO' && (
                            <Button variant="secondary" size="sm" onClick={() => {
                              void post('/recebimentos/' + recebimento.id + '/retomar')
                                .then(() => queryClient.invalidateQueries())
                                .catch((erro: Error) => showToast(erro.message, 'error'))
                            }}>Retomar</Button>
                          )}
                          {recebimento.status === 'RASCUNHO' && (
                              <>
                                {coletorAtivo && recebimento.notaFiscal && recebimento.conferenciaObrigatoria !== false && (
                                  <Button variant="secondary" size="sm" iconLeft={<ScanBarcode size={16} aria-hidden="true" />}
                                      onClick={() => navigate(ROTA_COLETOR_RECEBIMENTO + '?nota=' + recebimento.id)}>
                                    Conferir
                                  </Button>
                                )}
                                <Button variant="secondary" size="sm" iconLeft={<Pencil size={16} aria-hidden="true" />}
                                    onClick={() => openEdit(recebimento)}>
                                  Editar
                                </Button>
                                {recebimento.conferenciaObrigatoria !== true && (
                                  <Button variant="secondary" size="sm"
                                    onClick={() => setPending({ kind: 'confirmar', recebimento })}>
                                    Confirmar
                                  </Button>
                                )}
                                {usuario?.perfil === 'SUPERVISOR' && (
                                  <Button variant="secondary" size="sm" onClick={() => setDivergencia(recebimento)}>
                                    {recebimento.conferenciaObrigatoria === true && !recebimento.notaFiscal
                                      ? 'Autorizar sem NF' : 'Divergência'}
                                  </Button>
                                )}
                                <Button variant="danger" size="sm" onClick={() => setPending({ kind: 'cancelar', recebimento })}>
                                  Cancelar
                                </Button>
                              </>
                          )}
                        </div>
                      </td>
                    </tr>
                ))}
                </tbody>
              </table>
            </TablePanel>
          </div>
        )}

        {report && <RecebimentoReport recebimento={report} onClose={() => setReport(null)} />}
        {divergencia && (
          <RecebimentoDivergenciaDialog nota={divergencia} onClose={() => setDivergencia(null)} />
        )}
        {reopening && (
          <ReabrirDocumentoDialog
            title={'Reabrir recebimento #' + reopening.id}
            consequence="O estorno retirará do estoque as quantidades desta nota. Depois dos ajustes, confirme o recebimento novamente."
            onClose={() => setReopening(null)}
            onAuthorize={async (credentials) => {
              const reaberto = await reabrirRecebimento(reopening.id, credentials)
              queryClient.setQueryData<RecebimentoResponse[]>(['recebimentos'], (lista) =>
                lista?.map((item) => item.id === reaberto.id ? reaberto : item))
              invalidarRecebimentos(queryClient)
              showToast('Recebimento reaberto. O estorno foi registrado.', 'success')
              openEdit(reaberto)
            }}
          />
        )}

        <Modal
            open={modalOpen}
            title={editing ? 'Editar recebimento' : 'Novo recebimento'}
            size="wide"
            onClose={closeModal}
            footer={
              <>
                <Button variant="secondary" onClick={closeModal}>
                  Cancelar
                </Button>
                <Button
                    type="submit"
                    form="recebimento-form"
                    variant="primary"
                    loading={criar.isPending || editar.isPending}
                >
                  {criar.isPending || editar.isPending ? 'Salvando...' : 'Salvar'}
                </Button>
              </>
            }
        >
          <form id="recebimento-form" className="form form--grid" onSubmit={handleSubmit} noValidate>
            <div className="field field--wide">
              <SelecionarPrevisaoRecebimento selecionada={form.previsaoId}
                onChange={(p) => setForm((f) => ({ ...f, previsaoId: p?.id,
                  fornecedor: p?.fornecedor ?? f.fornecedor, fornecedorId: p?.fornecedorId ?? f.fornecedorId }))} />
            </div>
            <SelecionarEntidade papel="FORNECEDOR" selecionada={form.fornecedorId} nome={form.fornecedor}
              manual={{ id: 'recebimento-fornecedor', readOnly: Boolean(form.previsaoId),
                onChange: (e) => setForm((f) => ({ ...f, fornecedor: e.target.value, fornecedorId: undefined })) }}
              erroManual={fieldErrors.fornecedor}
              onChange={(entidade) => setForm((f) => ({ ...f, fornecedorId: entidade?.id, fornecedor: entidade?.nome ?? f.fornecedor }))} />

            <div className="field">
              <label className="field__label" htmlFor="recebimento-data">
                Data
              </label>
              <input
                  id="recebimento-data"
                  className="field__input"
                  type="date"
                  value={form.data}
                  aria-invalid={Boolean(fieldErrors.data)}
                  aria-describedby={fieldErrors.data ? 'recebimento-data-error' : undefined}
                  onChange={(e) => setForm((f) => ({ ...f, data: e.target.value }))}
              />
              <FieldError id="recebimento-data-error" message={fieldErrors.data} />
            </div>

            <div className="field field--wide">
              <label className="field__label" htmlFor="recebimento-nota-fiscal">Nota fiscal</label>
              <input id="recebimento-nota-fiscal" className="field__input" maxLength={60} value={form.notaFiscal}
                  aria-describedby="recebimento-nota-hint recebimento-nota-error"
                  onChange={(e) => setForm((f) => ({ ...f, notaFiscal: e.target.value }))} />
              <p id="recebimento-nota-hint" className="field__hint">
                Informe o número com a série ou a chave da NF-e. O coletor usa a nota para agrupar os itens.
                {editing?.itens.some((item) => item.quantidadeConferida > 0) && ' Salvar alterações reinicia a conferência.'}
              </p>
              <FieldError id="recebimento-nota-error" message={fieldErrors.notaFiscal} />
            </div>

            <fieldset className="items-fieldset">
              <legend className="field__label">Itens *</legend>
              <p className="field__hint">Informe a quantidade e o custo da nota na unidade base do produto. Para uma caixa, divida o valor da caixa pela quantidade de unidades.</p>
              <div className="item-columns" aria-hidden="true">
                <span>Produto</span>
                <span>Quantidade</span>
                <span>Custo unitário da nota</span>
              </div>
              {form.itens.map((item, index) => (
                  <div className="item-row" key={index}>
                    {item.informacaoNfe && <p className="field__hint" style={{ gridColumn: '1 / -1' }}>
                      NF-e · {item.informacaoNfe}{!item.produtoId && ' · Vincule a um produto cadastrado'}
                    </p>}
                    <select
                        className="field__input"
                        aria-label={`Produto do item ${index + 1}`}
                        value={item.produtoId}
                        onChange={(e) => {
                          const produtoId = e.target.value
                          const manterLote = item.informacaoNfe && produtosSelecionaveis.get(Number(produtoId))?.controlaLote
                          updateItem(index, { produtoId, ...(manterLote ? {} : { codigoLote: '', validade: '' }) })
                        }}
                    >
                      <option value="" disabled>
                        {produtosQuery.isLoading
                            ? 'Carregando produtos...'
                            : 'Selecione um produto'}
                      </option>
                      {[...produtosSelecionaveis.values()].map((p) => (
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
                    <input
                        className="field__input item-row__valor"
                        type="number"
                        min={0}
                        step="0.000001"
                        aria-label={`Custo unitário do item ${index + 1}`}
                        placeholder="R$ unit."
                        value={item.custoUnitario}
                        onChange={(e) => updateItem(index, { custoUnitario: e.target.value })}
                    />
                    <button
                        type="button"
                        className="icon-btn icon-btn--danger"
                        aria-label={`Remover item ${index + 1}`}
                        disabled={form.itens.length === 1}
                        onClick={() => removeItem(index)}
                    >
                      <Trash2 size={16} aria-hidden="true" />
                    </button>
                    {(produtosSelecionaveis.get(Number(item.produtoId))?.controlaLote || item.codigoLote) && (
                      <div className="filters" style={{ gridColumn: '1 / -1' }}>
                        <label className="field">
                          <span className="field__label">Lote</span>
                          <input className="field__input" value={item.codigoLote} required maxLength={60}
                            onChange={(e) => updateItem(index, { codigoLote: e.target.value })} />
                        </label>
                        <label className="field">
                          <span className="field__label">Validade</span>
                          <input className="field__input" type="date" value={item.validade} required
                            onChange={(e) => updateItem(index, { validade: e.target.value })} />
                        </label>
                      </div>
                    )}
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
                Total da nota: <strong>{formatarMoeda(totalForm)}</strong>
              </p>
            </fieldset>
          </form>
        </Modal>

        <ConfirmDialog
            open={pending !== null}
            title={
              pending?.kind === 'confirmar'
                  ? 'Confirmar recebimento'
                  : 'Cancelar recebimento'
            }
            message={
              pending
                  ? pending.kind === 'confirmar'
                      ? `Confirmar o recebimento #${pending.recebimento.id}? O recebimento atualizará o saldo físico e o custo médio do estoque.`
                      : `Cancelar o recebimento #${pending.recebimento.id}? Se ja confirmado, o estoque sera revertido.`
                  : ''
            }
            confirmLabel={pending?.kind === 'confirmar' ? 'Confirmar' : 'Cancelar recebimento'}
            cancelLabel="Voltar"
            onConfirm={handleConfirmAction}
            onCancel={() => setPending(null)}
        />
      </section>
  )
}
