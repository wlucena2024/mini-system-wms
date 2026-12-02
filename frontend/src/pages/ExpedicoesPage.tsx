import { TablePanel } from '../components/TablePanel'
import { PageHeader } from '../components/PageHeader'
import { Truck, FileText, Pencil, Plus, RotateCcw, ScanBarcode } from 'lucide-react'
import { useSearchParams } from 'react-router-dom'
import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useQueryClient } from '@tanstack/react-query'
import { reabrirExpedicao } from '../api/expedicoes'
import { ROTAS_COLETORES_SAIDA } from '../auth/permissoesTelas'
import { useAuth } from '../auth/AuthContext'
import { FaturamentoExpedicaoDialog } from '../components/FaturamentoExpedicaoDialog'
import { ReabrirDocumentoDialog } from '../components/ReabrirDocumentoDialog'
import type { FormEvent } from 'react'
import { ApiError, post } from '../api/client'
import type {
  ExpedicaoResponse,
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
import {
  useCancelarExpedicao,
  useCriarExpedicao,
  useEditarExpedicao,
  invalidarExpedicoes,
  useExpedicoes,
  useExpedir,
  useStatusColetoresSaida,
} from '../hooks/useExpedicoes'
import { usePedidosParaExpedicao } from '../hooks/useConsultasOperacionais'
import { useToast } from '../hooks/useToast'

interface FormState {
  pedidoId: string
  transportadora: string
  transportadoraId?: number
  observacao: string
}

const EMPTY_FORM: FormState = {
  pedidoId: '',
  transportadora: '',
  observacao: '',
}

type PendingAction = {
  kind: 'expedir' | 'cancelar'
  expedicao: ExpedicaoResponse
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

export function ExpedicoesPage() {
  const { usuario } = useAuth()
  const armazem = usuario?.armazemTipo === 'ARMAZEM'
  const { showToast } = useToast()
  const navigate = useNavigate()
  const estadoColetores = useStatusColetoresSaida()
  const coletoresAtivos = estadoColetores.data?.ativo
  const usarColetor = (expedicao: ExpedicaoResponse) =>
    expedicao.fluxoSaida ? expedicao.fluxoSaida !== 'BALCAO' : coletoresAtivos
  const usarCheckout = (expedicao: ExpedicaoResponse) =>
    expedicao.fluxoSaida ? expedicao.fluxoSaida === 'CHECKOUT_VOLUMES' : estadoColetores.data?.checkoutAtivo
  const query = useExpedicoes()
  const [params, setParams] = useSearchParams()
  const documento = params.get('documento')
  const expedicoes = (query.data ?? []).filter((item) => !documento || String(item.id) === documento)
  const pedidosQuery = usePedidosParaExpedicao()
  const criar = useCriarExpedicao()
  const editar = useEditarExpedicao()
  const queryClient = useQueryClient()
  const expedirMut = useExpedir()
  const cancelar = useCancelarExpedicao()

  const [editing, setEditing] = useState<ExpedicaoResponse | null>(null)
  const [reopening, setReopening] = useState<ExpedicaoResponse | null>(null)
  const [faturamento, setFaturamento] = useState<ExpedicaoResponse | null>(null)
  const [modalOpen, setModalOpen] = useState(false)
  const [form, setForm] = useState<FormState>(EMPTY_FORM)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [pending, setPending] = useState<PendingAction | null>(null)

  const pedidosDisponiveis = pedidosQuery.data ?? []

  function openCreate() {
    setEditing(null)
    setForm(EMPTY_FORM)
    setFieldErrors({})
    setModalOpen(true)
  }

  function openEdit(expedicao: ExpedicaoResponse) {
    setEditing(expedicao)
    setForm({
      pedidoId: String(expedicao.pedidoId),
      transportadora: expedicao.transportadora ?? '',
      transportadoraId: expedicao.transportadoraId ?? undefined,
      observacao: expedicao.observacao ?? '',
    })
    setFieldErrors({})
    setModalOpen(true)
  }

  function closeModal() {
    setEditing(null)
    setModalOpen(false)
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

    if (form.pedidoId === '') {
      setFieldErrors({ pedidoId: 'Selecione um pedido.' })
      return
    }

    const body = {
      transportadoraId: form.transportadoraId,
      transportadora: form.transportadora.trim() || undefined,
      observacao: form.observacao.trim() || undefined,
    }

    try {
      if (editing) {
        await editar.mutateAsync({ id: editing.id, body })
        showToast('Expedição atualizada. Confirme para concluir a expedição.', 'success')
      } else {
        await criar.mutateAsync({ ...body, pedidoId: Number(form.pedidoId) })
        showToast('Expedição criada.', 'success')
      }
      closeModal()
    } catch (err) {
      handleApiError(err, 'Não foi possível salvar a expedição.')
    }
  }

  async function handleConfirmAction() {
    if (!pending) {
      return
    }
    const { kind, expedicao } = pending
    try {
      if (kind === 'expedir') {
        await expedirMut.mutateAsync(expedicao.id)
        showToast('Expedicao realizada.', 'success')
      } else {
        await cancelar.mutateAsync(expedicao.id)
        showToast('Expedicao cancelada.', 'success')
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
      {documento && <Button variant="secondary" size="sm" onClick={() => setParams({})}>Ver todas as expedições</Button>}
      <PageHeader title="Expedições" icon={Truck}>
        <Button
          variant="primary"
          onClick={openCreate}
          iconLeft={<Plus size={16} aria-hidden="true" />}
        >
          Nova expedicao
        </Button>
      </PageHeader>

      {query.isLoading && <Spinner label="Carregando expedicoes..." />}

      {query.isError && (
        <ErrorState
          message="Nao foi possivel carregar as expedicoes."
          onRetry={() => query.refetch()}
        />
      )}

      {query.isSuccess && expedicoes.length === 0 && (
        <EmptyState
          title="Nenhuma expedicao"
          message="Crie a primeira expedicao a partir de um pedido."
          action={
            <Button
              variant="primary"
              onClick={openCreate}
              iconLeft={<Plus size={16} aria-hidden="true" />}
            >
              Nova expedicao
            </Button>
          }
        />
      )}

      {query.isSuccess && expedicoes.length > 0 && (
        <TablePanel title="Expedições registradas" count={expedicoes.length}>
          <table className="table">
            <thead>
              <tr>
                <th className="table__num">#</th>
                <th>Pedido</th>
                <th>Data</th>
                <th>Transportadora</th>
                <th>Status</th>
                {armazem && <th>NF-e</th>}
                {coletoresAtivos && <th>Separação</th>}
                <th className="table__actions-col">Ações</th>
              </tr>
            </thead>
            <tbody>
              {expedicoes.map((expedicao) => (
                <tr key={expedicao.id}>
                  <td className="table__num">{expedicao.id}</td>
                  <td>{expedicao.pedidoNumero}</td>
                  <td>{expedicao.data}</td>
                  <td>{expedicao.transportadora ?? '-'}</td>
                  <td>
                    <StatusBadge status={expedicao.status} />
                  </td>
                  {armazem && <td>
                    {(expedicao.faturamento || expedicao.status === 'PENDENTE') ? (
                      <Button variant="ghost" size="sm" iconLeft={<FileText size={16} aria-hidden="true" />}
                        onClick={() => setFaturamento(expedicao)}>
                        {expedicao.faturamento ? 'NF-e ' + expedicao.faturamento.numero : 'Registrar NF-e'}
                      </Button>
                    ) : '—'}
                  </td>}
                  {coletoresAtivos && (
                    <td>{expedicao.pedidoSeparado ? 'Concluída' : expedicao.status === 'PENDENTE' ? 'Pendente' : '—'}</td>
                  )}
                  <td className="table__actions">
                    {expedicao.status === 'EXPEDIDO' && (
                      <Button variant="secondary" size="sm" iconLeft={<RotateCcw size={16} aria-hidden="true" />}
                          onClick={() => setReopening(expedicao)}>
                        Reabrir
                      </Button>
                    )}
                    {expedicao.status === 'CANCELADO' && (
                      <Button type="button" variant="secondary" onClick={() => {
                        void post('/expedicoes/' + expedicao.id + '/retomar')
                          .then(() => queryClient.invalidateQueries())
                          .catch((erro: Error) => showToast(erro.message, 'error'))
                      }}>Retomar</Button>
                    )}
                    {expedicao.status === 'PENDENTE' && (
                      <>
                        <Button variant="secondary" size="sm" iconLeft={<Pencil size={16} aria-hidden="true" />}
                            onClick={() => openEdit(expedicao)}>
                          Editar
                        </Button>
                        {usarColetor(expedicao) ? (
                          <Button variant="secondary" size="sm" iconLeft={<ScanBarcode size={16} aria-hidden="true" />}
                              onClick={() => navigate(expedicao.pedidoSeparado
                                ? usarCheckout(expedicao) && !expedicao.checkoutConcluido
                                  ? ROTAS_COLETORES_SAIDA.checkout + '?documento=' + expedicao.pedidoId
                                  : ROTAS_COLETORES_SAIDA.expedicao + '?documento=' + expedicao.id
                                : ROTAS_COLETORES_SAIDA.separacao + '?documento=' + expedicao.pedidoId)}>
                            {expedicao.pedidoSeparado
                              ? usarCheckout(expedicao) && !expedicao.checkoutConcluido ? 'Fazer checkout' : 'Conferir expedição'
                              : 'Separar pedido'}
                          </Button>
                        ) : estadoColetores.isSuccess && (
                          <Button variant="secondary" size="sm" onClick={() => setPending({ kind: 'expedir', expedicao })}>
                            Expedir
                          </Button>
                        )}
                        <Button
                          variant="danger"
                          size="sm"
                          onClick={() => setPending({ kind: 'cancelar', expedicao })}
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

      {faturamento && <FaturamentoExpedicaoDialog expedicao={faturamento} onClose={() => setFaturamento(null)} />}
      {reopening && (
        <ReabrirDocumentoDialog
          title={'Reabrir expedição #' + reopening.id}
          consequence="Os itens do pedido voltarão ao estoque como reservados. A nova confirmação dará baixa nesses itens."
          onClose={() => setReopening(null)}
          onAuthorize={async (credentials) => {
            const reaberta = await reabrirExpedicao(reopening.id, credentials)
            queryClient.setQueryData<ExpedicaoResponse[]>(['expedicoes'], (lista) =>
              lista?.map((item) => item.id === reaberta.id ? reaberta : item))
            invalidarExpedicoes(queryClient)
            showToast('Expedição reaberta. O estorno foi registrado.', 'success')
            openEdit(reaberta)
          }}
        />
      )}

      <Modal
        open={modalOpen}
        title={editing ? 'Editar expedição' : 'Nova expedição'}
        size="wide"
        onClose={closeModal}
        footer={
          <>
            <Button variant="secondary" onClick={closeModal}>
              Cancelar
            </Button>
            <Button
              type="submit"
              form="expedicao-form"
              variant="primary"
              loading={criar.isPending || editar.isPending}
            >
              {criar.isPending || editar.isPending ? 'Salvando...' : 'Salvar'}
            </Button>
          </>
        }
      >
        <form id="expedicao-form" className="form form--grid" onSubmit={handleSubmit} noValidate>
          <div className="field">
            <label className="field__label" htmlFor="expedicao-pedido">
              Pedido *
            </label>
            {editing ? (
              <input className="field__input" id="expedicao-pedido" value={editing.pedidoNumero} readOnly />
            ) : (
            <select
              id="expedicao-pedido"
              className="field__input"
              required
              value={form.pedidoId}
              aria-invalid={Boolean(fieldErrors.pedidoId)}
              aria-describedby={
                fieldErrors.pedidoId ? 'expedicao-pedido-error' : undefined
              }
              onChange={(e) => setForm((f) => ({ ...f, pedidoId: e.target.value }))}
            >
              <option value="" disabled>
                {pedidosQuery.isLoading
                  ? 'Carregando pedidos...'
                  : 'Selecione um pedido'}
              </option>
              {pedidosDisponiveis.map((p) => (
                <option key={p.id} value={p.id}>
                  {p.numero}
                  {p.cliente ? ` - ${p.cliente}` : ''}
                </option>
              ))}
            </select>
            )}
            <FieldError id="expedicao-pedido-error" message={fieldErrors.pedidoId} />
          </div>

          <div className="field">
            <label className="field__label" htmlFor="expedicao-transportadora">
              Transportadora
            </label>
            <input
              id="expedicao-transportadora"
              className="field__input"
              type="text"
              value={form.transportadora}
              aria-invalid={Boolean(fieldErrors.transportadora)}
              aria-describedby={
                fieldErrors.transportadora
                  ? 'expedicao-transportadora-error'
                  : undefined
              }
              onChange={(e) =>
                setForm((f) => ({ ...f, transportadora: e.target.value, transportadoraId: undefined }))
              }
            />
            <FieldError
              id="expedicao-transportadora-error"
              message={fieldErrors.transportadora}
            />
            <SelecionarEntidade papel="TRANSPORTADORA" selecionada={form.transportadoraId} nome={form.transportadora}
              onChange={(entidade) => setForm((f) => ({ ...f, transportadoraId: entidade?.id,
                transportadora: entidade?.nome ?? f.transportadora }))} />
          </div>

          <div className="field">
            <label className="field__label" htmlFor="expedicao-observacao">
              Observação
            </label>
            <textarea
              id="expedicao-observacao"
              className="field__input"
              rows={3}
              value={form.observacao}
              aria-invalid={Boolean(fieldErrors.observacao)}
              aria-describedby={
                fieldErrors.observacao ? 'expedicao-observacao-error' : undefined
              }
              onChange={(e) => setForm((f) => ({ ...f, observacao: e.target.value }))}
            />
            <FieldError
              id="expedicao-observacao-error"
              message={fieldErrors.observacao}
            />
          </div>
        </form>
      </Modal>

      <ConfirmDialog
        open={pending !== null}
        title={pending?.kind === 'expedir' ? 'Expedir mercadoria' : 'Cancelar expedicao'}
        message={
          pending
            ? pending.kind === 'expedir'
              ? `Expedir a expedicao #${pending.expedicao.id} (pedido ${pending.expedicao.pedidoNumero})?`
              : `Cancelar a expedicao #${pending.expedicao.id}? O estoque sera revertido conforme o modo.`
            : ''
        }
        confirmLabel={pending?.kind === 'expedir' ? 'Expedir' : 'Cancelar expedicao'}
        cancelLabel="Voltar"
        onConfirm={handleConfirmAction}
        onCancel={() => setPending(null)}
      />
    </section>
  )
}
