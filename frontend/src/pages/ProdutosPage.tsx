import { TablePanel } from '../components/TablePanel'
import { PageHeader } from '../components/PageHeader'
import { Package, Pencil, Plus, RotateCcw, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { useAbrirCadastroPeloMenu } from '../hooks/useAbrirCadastroPeloMenu'
import type { FormEvent } from 'react'
import { ApiError } from '../api/client'
import type { CadastroProdutoRequest, ProdutoResponse, Violation } from '../api/types'
import { Button } from '../components/Button'
import { ConfirmDialog } from '../components/ConfirmDialog'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { FieldError } from '../components/FieldError'
import { Modal } from '../components/Modal'
import { Spinner } from '../components/Spinner'
import { StatusBadge } from '../components/StatusBadge'
import {
  useAtualizarProduto,
  useCriarProduto,
  useExcluirProduto,
  useReativarProduto,
  useProdutos,
} from '../hooks/useProdutos'
import { useUnidadesParaProduto } from '../hooks/useConsultasOperacionais'
import { useToast } from '../hooks/useToast'
import { formatarMoeda, paraNumero } from '../utils/moeda'

interface FormState {
  codigo: string
  ean13: string
  nome: string
  descricao: string
  unidadeMedidaId: string
  estoqueMinimo: string
  valorUnitario: string
}

const EMPTY_FORM: FormState = {
  codigo: '',
  ean13: '',
  nome: '',
  descricao: '',
  unidadeMedidaId: '',
  estoqueMinimo: '',
  valorUnitario: '',
}

// Filtro ativo/inativo da listagem. '' = todos.
type FiltroAtivo = '' | 'true' | 'false'

const EMPTY_FILTRO: FiltroAtivo = 'true'

function filtroToParam(filtro: FiltroAtivo): boolean | undefined {
  if (filtro === 'true') return true
  if (filtro === 'false') return false
  return undefined
}

// Acao de remocao/reativacao resolvida por linha.
type RemocaoModo = 'inativar' | 'excluir'

interface RemocaoAlvo {
  produto: ProdutoResponse
  modo: RemocaoModo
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

/** Estoque baixo quando ha minimo definido e disponivel nao supera o minimo. */
function isEstoqueBaixo(produto: ProdutoResponse): boolean {
  return (
      produto.estoqueMinimo !== null && produto.saldoDisponivel <= produto.estoqueMinimo
  )
}

export function ProdutosPage() {
  const { showToast } = useToast()

  const [filtroAtivo, setFiltroAtivo] = useState<FiltroAtivo>(EMPTY_FILTRO)
  const query = useProdutos(filtroToParam(filtroAtivo))
  const unidadesQuery = useUnidadesParaProduto()
  const criar = useCriarProduto()
  const atualizar = useAtualizarProduto()
  const excluir = useExcluirProduto()
  const reativar = useReativarProduto()

  const [modalOpen, setModalOpen] = useState(false)
  const [editing, setEditing] = useState<ProdutoResponse | null>(null)
  const [form, setForm] = useState<FormState>(EMPTY_FORM)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [toRemove, setToRemove] = useState<RemocaoAlvo | null>(null)
  const [toReactivate, setToReactivate] = useState<ProdutoResponse | null>(null)

  const saving = criar.isPending || atualizar.isPending
  const unidadesAtivas = unidadesQuery.data ?? []

  function openCreate() {
    setEditing(null)
    setForm(EMPTY_FORM)
    setFieldErrors({})
    setModalOpen(true)
  }

  useAbrirCadastroPeloMenu(openCreate)

  function openEdit(produto: ProdutoResponse) {
    setEditing(produto)
    setForm({
      codigo: produto.codigo,
      ean13: produto.ean13 ?? '',
      nome: produto.nome,
      descricao: produto.descricao ?? '',
      unidadeMedidaId: String(produto.unidadeMedidaId),
      estoqueMinimo: produto.estoqueMinimo === null ? '' : String(produto.estoqueMinimo),
      valorUnitario: produto.valorUnitario ? String(produto.valorUnitario) : '',
    })
    setFieldErrors({})
    setModalOpen(true)
  }

  function closeModal() {
    setModalOpen(false)
    setEditing(null)
    setFieldErrors({})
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

    const estoqueMinimoTrim = form.estoqueMinimo.trim()
    const ean13 = form.ean13.trim()
    if (ean13 && !/^[0-9]{13}$/.test(ean13)) {
      setFieldErrors({ ean13: 'Informe os 13 dígitos do código de barras.' })
      return
    }
    const body: CadastroProdutoRequest = {
      codigo: form.codigo.trim(),
      ean13,
      nome: form.nome.trim(),
      descricao: form.descricao.trim() ? form.descricao.trim() : undefined,
      unidadeMedidaId: Number(form.unidadeMedidaId),
      estoqueMinimo: estoqueMinimoTrim === '' ? null : Number(estoqueMinimoTrim),
      // Vazio = mantem o valor atual (o recebimento tambem atualiza este valor).
      valorUnitario: paraNumero(form.valorUnitario),
    }

    try {
      if (editing) {
        await atualizar.mutateAsync({ id: editing.id, body })
        showToast('Produto atualizado.', 'success')
      } else {
        await criar.mutateAsync(body)
        showToast('Produto criado.', 'success')
      }
      closeModal()
    } catch (err) {
      handleApiError(err, 'Nao foi possivel salvar o produto.')
    }
  }

  async function handleRemove() {
    if (!toRemove) {
      return
    }
    const { produto, modo } = toRemove
    try {
      await excluir.mutateAsync(produto.id)
      showToast(modo === 'inativar' ? 'Produto inativado.' : 'Produto excluido.', 'success')
    } catch (err) {
      handleApiError(
          err,
          modo === 'inativar'
              ? 'Nao foi possivel inativar o produto.'
              : 'Nao foi possivel excluir o produto.',
      )
    } finally {
      setToRemove(null)
    }
  }

  // Reativacao: endpoint dedicado POST /api/produtos/{id}/reativar (ativo = true).
  async function handleReactivate() {
    if (!toReactivate) {
      return
    }
    const produto = toReactivate
    try {
      await reativar.mutateAsync(produto.id)
      showToast('Produto reativado.', 'success')
    } catch (err) {
      handleApiError(err, 'Nao foi possivel reativar o produto.')
    } finally {
      setToReactivate(null)
    }
  }

  return (
      <section className="page">
        <PageHeader title="Produtos" icon={Package}>
          <Button
              variant="primary"
              onClick={openCreate}
              iconLeft={<Plus size={16} aria-hidden="true" />}
          >
            Novo produto
          </Button>
        </PageHeader>

        <p className="page__hint">
          O monitoramento de saldos e movimentacoes vive na tela Estoque. Aqui o foco e
          o cadastro dos dados do produto.
        </p>

        <div className="filters">
          <div className="field">
            <label className="field__label" htmlFor="filtro-ativo">
              Situacao
            </label>
            <select
                id="filtro-ativo"
                className="field__input"
                value={filtroAtivo}
                onChange={(e) => setFiltroAtivo(e.target.value as FiltroAtivo)}
            >
              <option value="true">Ativos</option>
              <option value="false">Inativos</option>
              <option value="">Todos</option>
            </select>
          </div>
        </div>

        {query.isLoading && <Spinner label="Carregando produtos..." />}

        {query.isError && (
            <ErrorState
                message="Nao foi possivel carregar os produtos."
                onRetry={() => query.refetch()}
            />
        )}

        {query.isSuccess && query.data.length === 0 && (
            <EmptyState
                title="Nenhum produto"
                message="Cadastre o primeiro produto."
                action={
                  <Button
                      variant="primary"
                      onClick={openCreate}
                      iconLeft={<Plus size={16} aria-hidden="true" />}
                  >
                    Novo produto
                  </Button>
                }
            />
        )}

        {query.isSuccess && query.data.length > 0 && (
            <TablePanel title="Produtos cadastrados" count={query.data.length}>
              <table className="table">
                <thead>
                <tr>
                  <th>Codigo</th>
                  <th>Nome</th>
                  <th>EAN-13</th>
                  <th>Unid.</th>
                  <th className="table__num">Fisico</th>
                  <th className="table__num">Reservado</th>
                  <th className="table__num">Disponivel</th>
                  <th className="table__num">Min.</th>
                  <th className="table__num">Valor unit.</th>
                  <th>Situacao</th>
                  <th className="table__actions-col">Acoes</th>
                </tr>
                </thead>
                <tbody>
                {query.data.map((produto) => {
                  const baixo = produto.ativo && isEstoqueBaixo(produto)
                  const temEstoque = produto.saldoFisico > 0
                  return (
                      <tr key={produto.id} className={baixo ? 'row--alert' : undefined}>
                        <td>{produto.codigo}</td>
                        <td>{produto.nome}</td>
                        <td>{produto.ean13 || '—'}</td>
                        <td>{produto.unidadeSigla}</td>
                        <td className="table__num">{produto.saldoFisico}</td>
                        <td className="table__num">{produto.saldoReservado}</td>
                        <td className="table__num">
                          {produto.saldoDisponivel}
                          {baixo && (
                              <span className="badge badge--warning" style={{ marginLeft: 8 }}>
                          Estoque baixo
                        </span>
                          )}
                        </td>
                        <td className="table__num">{produto.estoqueMinimo ?? '-'}</td>
                        <td className="table__num">{formatarMoeda(produto.valorUnitario)}</td>
                        <td>
                          <StatusBadge status={produto.ativo ? 'ATIVO' : 'INATIVO'} />

                        </td>
                        <td className="table__actions">
                          <button
                              type="button"
                              className="icon-btn"
                              aria-label={`Editar produto ${produto.codigo}`}
                              onClick={() => openEdit(produto)}
                          >
                            <Pencil size={16} aria-hidden="true" />
                          </button>
                          {produto.ativo ? (
                              <button
                                  type="button"
                                  className="icon-btn icon-btn--danger"
                                  aria-label={
                                    temEstoque
                                        ? `Inativar produto ${produto.codigo}`
                                        : `Excluir produto ${produto.codigo}`
                                  }
                                  title={temEstoque ? 'Inativar' : 'Excluir'}
                                  onClick={() =>
                                      setToRemove({
                                        produto,
                                        modo: temEstoque ? 'inativar' : 'excluir',
                                      })
                                  }
                              >
                                <Trash2 size={16} aria-hidden="true" />
                              </button>
                          ) : (
                              <button
                                  type="button"
                                  className="icon-btn"
                                  aria-label={`Reativar produto ${produto.codigo}`}
                                  title="Reativar"
                                  onClick={() => setToReactivate(produto)}
                              >
                                <RotateCcw size={16} aria-hidden="true" />
                              </button>
                          )}
                        </td>
                      </tr>
                  )
                })}
                </tbody>
              </table>
            </TablePanel>
        )}

        <Modal
            open={modalOpen}
            title={editing ? 'Editar produto' : 'Novo produto'}
            size="wide"
            onClose={closeModal}
            footer={
              <>
                <Button variant="secondary" onClick={closeModal}>
                  Cancelar
                </Button>
                <Button
                    type="submit"
                    form="produto-form"
                    variant="primary"
                    loading={saving}
                >
                  {saving ? 'Salvando...' : 'Salvar'}
                </Button>
              </>
            }
        >
          <form id="produto-form" className="form form--grid" onSubmit={handleSubmit} noValidate>
            <div className="field">
              <label className="field__label" htmlFor="produto-codigo">
                Código *
              </label>
              <input
                  id="produto-codigo"
                  className="field__input"
                  type="text"
                  required
                  value={form.codigo}
                  aria-invalid={Boolean(fieldErrors.codigo)}
                  aria-describedby={fieldErrors.codigo ? 'produto-codigo-error' : undefined}
                  onChange={(e) => setForm((f) => ({ ...f, codigo: e.target.value }))}
              />
              <FieldError id="produto-codigo-error" message={fieldErrors.codigo} />
            </div>

            <div className="field">
              <label className="field__label" htmlFor="produto-nome">
                Nome *
              </label>
              <input
                  id="produto-nome"
                  className="field__input"
                  type="text"
                  required
                  value={form.nome}
                  aria-invalid={Boolean(fieldErrors.nome)}
                  aria-describedby={fieldErrors.nome ? 'produto-nome-error' : undefined}
                  onChange={(e) => setForm((f) => ({ ...f, nome: e.target.value }))}
              />
              <FieldError id="produto-nome-error" message={fieldErrors.nome} />
            </div>

            <div className="field">
              <label className="field__label" htmlFor="produto-ean13">EAN-13</label>
              <input id="produto-ean13" className="field__input" inputMode="numeric"
                  value={form.ean13} aria-invalid={Boolean(fieldErrors.ean13)}
                  aria-describedby="produto-ean13-hint produto-ean13-error"
                  onChange={(e) => setForm((f) => ({ ...f, ean13: e.target.value }))} />
              <p id="produto-ean13-hint" className="field__hint">Código de barras do produto com 13 dígitos.</p>
              <FieldError id="produto-ean13-error" message={fieldErrors.ean13} />
            </div>

            <div className="field">
              <label className="field__label" htmlFor="produto-descricao">
                Descrição
              </label>
              <input
                  id="produto-descricao"
                  className="field__input"
                  type="text"
                  value={form.descricao}
                  aria-invalid={Boolean(fieldErrors.descricao)}
                  aria-describedby={
                    fieldErrors.descricao ? 'produto-descricao-error' : undefined
                  }
                  onChange={(e) => setForm((f) => ({ ...f, descricao: e.target.value }))}
              />
              <FieldError id="produto-descricao-error" message={fieldErrors.descricao} />
            </div>

            <div className="field">
              <label className="field__label" htmlFor="produto-unidade">
                Unidade de medida *
              </label>
              <select
                  id="produto-unidade"
                  className="field__input"
                  required
                  value={form.unidadeMedidaId}
                  aria-invalid={Boolean(fieldErrors.unidadeMedidaId)}
                  aria-describedby={
                    fieldErrors.unidadeMedidaId ? 'produto-unidade-error' : undefined
                  }
                  onChange={(e) =>
                      setForm((f) => ({ ...f, unidadeMedidaId: e.target.value }))
                  }
              >
                <option value="" disabled>
                  {unidadesQuery.isLoading
                      ? 'Carregando unidades...'
                      : 'Selecione uma unidade'}
                </option>
                {unidadesAtivas.map((u) => (
                    <option key={u.id} value={u.id}>
                      {u.sigla}
                      {u.descricao ? ` - ${u.descricao}` : ''}
                    </option>
                ))}
              </select>
              <FieldError
                  id="produto-unidade-error"
                  message={fieldErrors.unidadeMedidaId}
              />
            </div>

            <div className="field">
              <label className="field__label" htmlFor="produto-estoque-minimo">
                Estoque mínimo
              </label>
              <input
                  id="produto-estoque-minimo"
                  className="field__input"
                  type="number"
                  min={0}
                  placeholder="Padrão da estratégia"
                  value={form.estoqueMinimo}
                  aria-invalid={Boolean(fieldErrors.estoqueMinimo)}
                  aria-describedby={
                    fieldErrors.estoqueMinimo ? 'produto-estoque-minimo-error' : undefined
                  }
                  onChange={(e) =>
                      setForm((f) => ({ ...f, estoqueMinimo: e.target.value }))
                  }
              />
              <FieldError
                  id="produto-estoque-minimo-error"
                  message={fieldErrors.estoqueMinimo}
              />
            </div>

            <div className="field">
              <label className="field__label" htmlFor="produto-valor-unitario">
                Valor unitário (R$)
              </label>
              <input
                  id="produto-valor-unitario"
                  className="field__input"
                  type="number"
                  min={0}
                  step="0.01"
                  placeholder="0,00"
                  value={form.valorUnitario}
                  aria-invalid={Boolean(fieldErrors.valorUnitario)}
                  aria-describedby="produto-valor-unitario-hint produto-valor-unitario-error"
                  onChange={(e) => setForm((f) => ({ ...f, valorUnitario: e.target.value }))}
              />
              <p className="field__hint" id="produto-valor-unitario-hint">
                Atualizado automaticamente ao confirmar um recebimento com o valor da nota.
                Os novos pedidos usam este valor.
              </p>
              <FieldError
                  id="produto-valor-unitario-error"
                  message={fieldErrors.valorUnitario}
              />
            </div>
          </form>
        </Modal>

        <ConfirmDialog
            open={toRemove !== null}
            title={toRemove?.modo === 'inativar' ? 'Inativar produto' : 'Excluir produto'}
            message={
              toRemove === null
                  ? ''
                  : toRemove.modo === 'inativar'
                      ? `Este produto possui estoque; ele sera inativado (nao excluido). Deseja inativar "${toRemove.produto.codigo}"?`
                      : `Deseja excluir o produto "${toRemove.produto.codigo}"? Esta acao nao pode ser desfeita.`
            }
            confirmLabel={toRemove?.modo === 'inativar' ? 'Inativar' : 'Excluir'}
            onConfirm={handleRemove}
            onCancel={() => setToRemove(null)}
        />

        <ConfirmDialog
            open={toReactivate !== null}
            title="Reativar produto"
            message={
              toReactivate
                  ? `Deseja reativar o produto "${toReactivate.codigo}"?`
                  : ''
            }
            confirmLabel="Reativar"
            onConfirm={handleReactivate}
            onCancel={() => setToReactivate(null)}
        />
      </section>
  )
}
