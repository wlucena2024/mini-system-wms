import { TablePanel } from '../components/TablePanel'
import { PageHeader } from '../components/PageHeader'
import { PackageCheck, Plus, Trash2 } from 'lucide-react'
import { useState } from 'react'
import type { FormEvent } from 'react'
import { ApiError } from '../api/client'
import type {
  CadastroRecebimentoRequest,
  RecebimentoResponse,
  Violation,
} from '../api/types'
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
  useRecebimentos,
} from '../hooks/useRecebimentos'
import { useToast } from '../hooks/useToast'
import { formatarMoeda, paraNumero } from '../utils/moeda'

interface ItemForm {
  produtoId: string
  quantidade: string
  valorUnitario: string
}

interface FormState {
  fornecedor: string
  data: string
  itens: ItemForm[]
}

const EMPTY_ITEM: ItemForm = { produtoId: '', quantidade: '', valorUnitario: '' }

const EMPTY_FORM: FormState = {
  fornecedor: '',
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
  const produtosQuery = useProdutosParaRecebimento()
  const criar = useCriarRecebimento()
  const confirmar = useConfirmarRecebimento()
  const cancelar = useCancelarRecebimento()

  const [modalOpen, setModalOpen] = useState(false)
  const [form, setForm] = useState<FormState>(EMPTY_FORM)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [itensError, setItensError] = useState<string | null>(null)
  const [pending, setPending] = useState<PendingAction | null>(null)

  const produtosAtivos = produtosQuery.data ?? []

  // Total da nota em edicao (quantidade x valor unitario de cada item).
  const totalForm = form.itens.reduce(
      (soma, item) => soma + (Number(item.quantidade) || 0) * (paraNumero(item.valorUnitario) ?? 0),
      0,
  )

  function openCreate() {
    setForm({ fornecedor: '', data: '', itens: [{ ...EMPTY_ITEM }] })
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

    const itensValidos = form.itens
        .filter((item) => item.produtoId !== '' && item.quantidade.trim() !== '')
        .map((item) => ({
          produtoId: Number(item.produtoId),
          quantidade: Number(item.quantidade),
          valorUnitario: paraNumero(item.valorUnitario),
        }))

    if (itensValidos.length === 0) {
      setItensError('Adicione ao menos um item com produto e quantidade.')
      return
    }
    if (itensValidos.some((item) => item.quantidade <= 0)) {
      setItensError('A quantidade de cada item deve ser maior que zero.')
      return
    }
    if (itensValidos.some((item) => item.valorUnitario === null || item.valorUnitario < 0)) {
      setItensError('Informe o valor unitario (R$) de cada item da nota.')
      return
    }

    const body: CadastroRecebimentoRequest = {
      fornecedor: form.fornecedor.trim() ? form.fornecedor.trim() : undefined,
      data: form.data.trim() ? form.data.trim() : undefined,
      itens: itensValidos.map((item) => ({
        produtoId: item.produtoId,
        quantidade: item.quantidade,
        valorUnitario: item.valorUnitario ?? 0,
      })),
    }

    try {
      await criar.mutateAsync(body)
      showToast('Recebimento criado.', 'success')
      closeModal()
    } catch (err) {
      handleApiError(err, 'Nao foi possivel criar o recebimento.')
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
          <Button
              variant="primary"
              onClick={openCreate}
              iconLeft={<Plus size={16} aria-hidden="true" />}
          >
            Novo recebimento
          </Button>
        </PageHeader>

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
            <TablePanel title="Recebimentos registrados" count={query.data.length}>
              <table className="table">
                <thead>
                <tr>
                  <th className="table__num">#</th>
                  <th>Fornecedor</th>
                  <th>Data</th>
                  <th>Itens</th>
                  <th className="table__num">Valor total</th>
                  <th>Status</th>
                  <th className="table__actions-col">Acoes</th>
                </tr>
                </thead>
                <tbody>
                {query.data.map((recebimento) => (
                    <tr key={recebimento.id}>
                      <td className="table__num">{recebimento.id}</td>
                      <td>{recebimento.fornecedor ?? '-'}</td>
                      <td>{recebimento.data}</td>
                      <td>{recebimento.itens.length}</td>
                      <td className="table__num">{formatarMoeda(recebimento.valorTotal)}</td>
                      <td>
                        <StatusBadge status={recebimento.status} />
                      </td>
                      <td className="table__actions">
                        {recebimento.status === 'RASCUNHO' && (
                            <>
                              <Button
                                  variant="secondary"
                                  size="sm"
                                  onClick={() =>
                                      setPending({ kind: 'confirmar', recebimento })
                                  }
                              >
                                Confirmar
                              </Button>
                              <Button
                                  variant="danger"
                                  size="sm"
                                  onClick={() =>
                                      setPending({ kind: 'cancelar', recebimento })
                                  }
                              >
                                Cancelar
                              </Button>
                            </>
                        )}
                      </td>
                    </tr>
                ))}
                </tbody>
              </table>
            </TablePanel>
        )}

        <Modal
            open={modalOpen}
            title="Novo recebimento"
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
                    loading={criar.isPending}
                >
                  {criar.isPending ? 'Salvando...' : 'Salvar'}
                </Button>
              </>
            }
        >
          <form id="recebimento-form" className="form form--grid" onSubmit={handleSubmit} noValidate>
            <div className="field">
              <label className="field__label" htmlFor="recebimento-fornecedor">
                Fornecedor
              </label>
              <input
                  id="recebimento-fornecedor"
                  className="field__input"
                  type="text"
                  value={form.fornecedor}
                  aria-invalid={Boolean(fieldErrors.fornecedor)}
                  aria-describedby={
                    fieldErrors.fornecedor ? 'recebimento-fornecedor-error' : undefined
                  }
                  onChange={(e) => setForm((f) => ({ ...f, fornecedor: e.target.value }))}
              />
              <FieldError
                  id="recebimento-fornecedor-error"
                  message={fieldErrors.fornecedor}
              />
            </div>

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

            <fieldset className="items-fieldset">
              <legend className="field__label">Itens *</legend>
              <div className="item-columns" aria-hidden="true">
                <span>Produto</span>
                <span>Quantidade</span>
                <span>Valor unitário</span>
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
                    <input
                        className="field__input item-row__valor"
                        type="number"
                        min={0}
                        step="0.01"
                        aria-label={`Valor unitario do item ${index + 1}`}
                        placeholder="R$ unit."
                        value={item.valorUnitario}
                        onChange={(e) => updateItem(index, { valorUnitario: e.target.value })}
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
                      ? `Confirmar o recebimento #${pending.recebimento.id}? O saldo fisico sera elevado e o valor unitario dos produtos sera atualizado com o valor da nota.`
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
