import { TablePanel } from '../components/TablePanel'
import { PageHeader } from '../components/PageHeader'
import { Ruler, Pencil, Plus, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { useAbrirCadastroPeloMenu } from '../hooks/useAbrirCadastroPeloMenu'
import type { FormEvent } from 'react'
import { ApiError } from '../api/client'
import type { CadastroUnidadeRequest, UnidadeResponse, Violation } from '../api/types'
import { Button } from '../components/Button'
import { ConfirmDialog } from '../components/ConfirmDialog'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { FieldError } from '../components/FieldError'
import { Modal } from '../components/Modal'
import { Spinner } from '../components/Spinner'
import {
  useAtualizarUnidade,
  useCriarUnidade,
  useExcluirUnidade,
  useUnidades,
} from '../hooks/useUnidades'
import { useToast } from '../hooks/useToast'

interface FormState {
  sigla: string
  descricao: string
  ativo: boolean
}

const EMPTY_FORM: FormState = { sigla: '', descricao: '', ativo: true }

function violationsToMap(violations: Violation[]): Record<string, string> {
  const map: Record<string, string> = {}
  for (const v of violations) {
    if (!map[v.field]) {
      map[v.field] = v.message
    }
  }
  return map
}

export function UnidadesPage() {
  const { showToast } = useToast()
  const query = useUnidades()
  const criar = useCriarUnidade()
  const atualizar = useAtualizarUnidade()
  const excluir = useExcluirUnidade()

  const [modalOpen, setModalOpen] = useState(false)
  const [editing, setEditing] = useState<UnidadeResponse | null>(null)
  const [form, setForm] = useState<FormState>(EMPTY_FORM)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [toExclude, setToExclude] = useState<UnidadeResponse | null>(null)

  const saving = criar.isPending || atualizar.isPending

  function openCreate() {
    setEditing(null)
    setForm(EMPTY_FORM)
    setFieldErrors({})
    setModalOpen(true)
  }

  useAbrirCadastroPeloMenu(openCreate)

  function openEdit(unidade: UnidadeResponse) {
    setEditing(unidade)
    setForm({
      sigla: unidade.sigla,
      descricao: unidade.descricao ?? '',
      ativo: unidade.ativo,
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
    const body: CadastroUnidadeRequest = {
      sigla: form.sigla.trim(),
      descricao: form.descricao.trim() ? form.descricao.trim() : undefined,
      ativo: form.ativo,
    }
    try {
      if (editing) {
        await atualizar.mutateAsync({ id: editing.id, body })
        showToast('Unidade atualizada.', 'success')
      } else {
        await criar.mutateAsync(body)
        showToast('Unidade criada.', 'success')
      }
      closeModal()
    } catch (err) {
      handleApiError(err, 'Nao foi possivel salvar a unidade.')
    }
  }

  async function handleExclude() {
    if (!toExclude) {
      return
    }
    const alvo = toExclude
    try {
      await excluir.mutateAsync(alvo.id)
      showToast('Unidade excluida.', 'success')
    } catch (err) {
      handleApiError(err, 'Nao foi possivel excluir a unidade.')
    } finally {
      setToExclude(null)
    }
  }

  return (
    <section className="page">
      <PageHeader title="Unidades de medida" icon={Ruler}>
        <Button
          variant="primary"
          onClick={openCreate}
          iconLeft={<Plus size={16} aria-hidden="true" />}
        >
          Nova unidade
        </Button>
      </PageHeader>

      {query.isLoading && <Spinner label="Carregando unidades..." />}

      {query.isError && (
        <ErrorState
          message="Nao foi possivel carregar as unidades."
          onRetry={() => query.refetch()}
        />
      )}

      {query.isSuccess && query.data.length === 0 && (
        <EmptyState
          title="Nenhuma unidade"
          message="Cadastre a primeira unidade de medida."
          action={
            <Button
              variant="primary"
              onClick={openCreate}
              iconLeft={<Plus size={16} aria-hidden="true" />}
            >
              Nova unidade
            </Button>
          }
        />
      )}

      {query.isSuccess && query.data.length > 0 && (
        <TablePanel title="Unidades cadastradas" count={query.data.length}>
          <table className="table">
            <thead>
              <tr>
                <th>Sigla</th>
                <th>Descricao</th>
                <th>Status</th>
                <th className="table__actions-col">Acoes</th>
              </tr>
            </thead>
            <tbody>
              {query.data.map((unidade) => (
                <tr key={unidade.id}>
                  <td>{unidade.sigla}</td>
                  <td>{unidade.descricao ?? '-'}</td>
                  <td>
                    <span
                      className={`badge badge--${unidade.ativo ? 'success' : 'neutral'}`}
                    >
                      {unidade.ativo ? 'Ativo' : 'Inativo'}
                    </span>
                  </td>
                  <td className="table__actions">
                    <button
                      type="button"
                      className="icon-btn"
                      aria-label={`Editar unidade ${unidade.sigla}`}
                      onClick={() => openEdit(unidade)}
                    >
                      <Pencil size={16} aria-hidden="true" />
                    </button>
                    <button
                      type="button"
                      className="icon-btn icon-btn--danger"
                      aria-label={`Excluir unidade ${unidade.sigla}`}
                      onClick={() => setToExclude(unidade)}
                    >
                      <Trash2 size={16} aria-hidden="true" />
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </TablePanel>
      )}

      <Modal
        open={modalOpen}
        title={editing ? 'Editar unidade' : 'Nova unidade'}
        onClose={closeModal}
        footer={
          <>
            <Button variant="secondary" onClick={closeModal}>
              Cancelar
            </Button>
            <Button
              type="submit"
              form="unidade-form"
              variant="primary"
              loading={saving}
            >
              {saving ? 'Salvando...' : 'Salvar'}
            </Button>
          </>
        }
      >
        <form id="unidade-form" className="form" onSubmit={handleSubmit} noValidate>
          <div className="field">
            <label className="field__label" htmlFor="unidade-sigla">
              Sigla *
            </label>
            <input
              id="unidade-sigla"
              className="field__input"
              type="text"
              maxLength={10}
              required
              value={form.sigla}
              aria-invalid={Boolean(fieldErrors.sigla)}
              aria-describedby={fieldErrors.sigla ? 'unidade-sigla-error' : undefined}
              onChange={(e) => setForm((f) => ({ ...f, sigla: e.target.value }))}
            />
            <FieldError id="unidade-sigla-error" message={fieldErrors.sigla} />
          </div>

          <div className="field">
            <label className="field__label" htmlFor="unidade-descricao">
              Descricao
            </label>
            <input
              id="unidade-descricao"
              className="field__input"
              type="text"
              value={form.descricao}
              aria-invalid={Boolean(fieldErrors.descricao)}
              aria-describedby={
                fieldErrors.descricao ? 'unidade-descricao-error' : undefined
              }
              onChange={(e) => setForm((f) => ({ ...f, descricao: e.target.value }))}
            />
            <FieldError id="unidade-descricao-error" message={fieldErrors.descricao} />
          </div>

          <div className="field field--checkbox">
            <input
              id="unidade-ativo"
              type="checkbox"
              checked={form.ativo}
              onChange={(e) => setForm((f) => ({ ...f, ativo: e.target.checked }))}
            />
            <label htmlFor="unidade-ativo">Ativo</label>
          </div>
        </form>
      </Modal>

      <ConfirmDialog
        open={toExclude !== null}
        title="Excluir unidade"
        message={
          toExclude
            ? `Deseja excluir a unidade "${toExclude.sigla}"? Ela sera desativada.`
            : ''
        }
        confirmLabel="Excluir"
        onConfirm={handleExclude}
        onCancel={() => setToExclude(null)}
      />
    </section>
  )
}
