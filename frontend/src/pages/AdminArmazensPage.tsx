import { Building2, Pause, Pencil, Play, Plus, Power, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { ApiError } from '../api/client'
import type { ArmazemResponse, StatusArmazem } from '../api/authTypes'
import { ArmazemFormModal } from '../components/ArmazemFormModal'
import { Button } from '../components/Button'
import { ConfirmDialog } from '../components/ConfirmDialog'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { Modal } from '../components/Modal'
import { Spinner } from '../components/Spinner'
import {
  useArmazens,
  useExcluirArmazem,
  useInativarArmazem,
  useReativarArmazem,
  useSuspenderArmazem,
} from '../hooks/useArmazens'
import { useToast } from '../hooks/useToast'
import { mascararDocumento } from '../utils/documento.ts'

const STATUS_LABEL: Record<StatusArmazem, string> = {
  ATIVO: 'Ativo',
  SUSPENSO: 'Suspenso',
  INATIVO: 'Inativo',
}

const STATUS_BADGE: Record<StatusArmazem, string> = {
  ATIVO: 'badge badge--success',
  SUSPENSO: 'badge badge--warning',
  INATIVO: 'badge badge--neutral',
}

type AcaoMotivo = { tipo: 'suspender' | 'inativar'; armazem: ArmazemResponse }

export function AdminArmazensPage() {
  const { showToast } = useToast()
  const query = useArmazens()
  const suspender = useSuspenderArmazem()
  const inativar = useInativarArmazem()
  const reativar = useReativarArmazem()
  const excluir = useExcluirArmazem()

  const [filtro, setFiltro] = useState<'' | StatusArmazem>('')
  // undefined = formulario fechado; null = novo; objeto = edicao.
  const [formulario, setFormulario] = useState<ArmazemResponse | null | undefined>(undefined)
  const [acaoMotivo, setAcaoMotivo] = useState<AcaoMotivo | null>(null)
  const [motivo, setMotivo] = useState('')
  const [reativando, setReativando] = useState<ArmazemResponse | null>(null)
  const [excluindo, setExcluindo] = useState<ArmazemResponse | null>(null)

  const armazens = query.data ?? []
  const visiveis = filtro ? armazens.filter((a) => a.status === filtro) : armazens
  const contar = (status: StatusArmazem) => armazens.filter((a) => a.status === status).length

  function mensagemDe(err: unknown, padrao: string): string {
    return err instanceof ApiError ? err.message : padrao
  }

  function abrirMotivo(tipo: AcaoMotivo['tipo'], armazem: ArmazemResponse) {
    setMotivo(tipo === 'suspender' ? 'Falta de pagamento da licença' : '')
    setAcaoMotivo({ tipo, armazem })
  }

  async function confirmarMotivo() {
    if (!acaoMotivo) {
      return
    }
    const { tipo, armazem } = acaoMotivo
    try {
      if (tipo === 'suspender') {
        await suspender.mutateAsync({ id: armazem.id, motivo: motivo.trim() })
        showToast(`${armazem.nome} foi suspenso.`, 'success')
      } else {
        await inativar.mutateAsync({ id: armazem.id, motivo: motivo.trim() })
        showToast(`${armazem.nome} foi inativado.`, 'success')
      }
      setAcaoMotivo(null)
    } catch (err) {
      showToast(mensagemDe(err, 'Não foi possível alterar o status.'), 'error')
    }
  }

  async function confirmarReativar() {
    if (!reativando) {
      return
    }
    try {
      await reativar.mutateAsync(reativando.id)
      showToast(`${reativando.nome} foi reativado.`, 'success')
      setReativando(null)
    } catch (err) {
      showToast(mensagemDe(err, 'Não foi possível reativar.'), 'error')
    }
  }

  async function confirmarExcluir() {
    if (!excluindo) {
      return
    }
    try {
      await excluir.mutateAsync(excluindo.id)
      showToast(`${excluindo.nome} foi excluído.`, 'success')
      setExcluindo(null)
    } catch (err) {
      showToast(mensagemDe(err, 'Não foi possível excluir.'), 'error')
    }
  }

  const processandoMotivo = suspender.isPending || inativar.isPending

  return (
    <section className="page">
      <div className="page__header">
        <h1 className="page__title">Armazéns e lojas</h1>
        <Button iconLeft={<Plus size={16} aria-hidden="true" />} onClick={() => setFormulario(null)}>
          Novo armazém/loja
        </Button>
      </div>

      <div className="stat-grid stat-grid--mb">
        <div className="stat-card">
          <span className="stat-card__label">Total cadastrado</span>
          <span className="stat-card__value">{armazens.length}</span>
        </div>
        <div className="stat-card">
          <span className="stat-card__label">Ativos</span>
          <span className="stat-card__value">{contar('ATIVO')}</span>
        </div>
        <div className={`stat-card${contar('SUSPENSO') > 0 ? ' stat-card--alert' : ''}`}>
          <span className="stat-card__label">Suspensos</span>
          <span className="stat-card__value">{contar('SUSPENSO')}</span>
        </div>
        <div className="stat-card">
          <span className="stat-card__label">Inativos</span>
          <span className="stat-card__value">{contar('INATIVO')}</span>
        </div>
      </div>

      <section className="panel" aria-label="Lista de armazéns e lojas">
        <div className="filters">
          <div className="field">
            <label className="field__label" htmlFor="filtro-status">
              Situação
            </label>
            <select
              id="filtro-status"
              className="field__input"
              value={filtro}
              onChange={(e) => setFiltro(e.target.value as '' | StatusArmazem)}
            >
              <option value="">Todas</option>
              <option value="ATIVO">Ativos</option>
              <option value="SUSPENSO">Suspensos</option>
              <option value="INATIVO">Inativos</option>
            </select>
          </div>
        </div>

        {query.isLoading && <Spinner label="Carregando armazéns..." />}
        {query.isError && (
          <ErrorState
            message="Não foi possível carregar os armazéns."
            onRetry={() => query.refetch()}
          />
        )}
        {query.isSuccess && visiveis.length === 0 && (
          <EmptyState
            title="Nenhum armazém"
            message={
              armazens.length === 0
                ? 'Cadastre o primeiro armazém ou loja para começar.'
                : 'Nenhum armazém com esta situação.'
            }
          />
        )}

        {query.isSuccess && visiveis.length > 0 && (
          <div className="table-wrapper">
            <table className="table">
              <thead>
                <tr>
                  <th>Nome / razão social</th>
                  <th>Tipo</th>
                  <th>Documento</th>
                  <th>Cidade/UF</th>
                  <th>Supervisor</th>
                  <th className="table__num">Usuários</th>
                  <th>Situação</th>
                  <th className="table__actions-col">Ações</th>
                </tr>
              </thead>
              <tbody>
                {visiveis.map((armazem) => (
                  <tr key={armazem.id}>
                    <td>
                      <Building2 size={14} aria-hidden="true" /> {armazem.nome}
                      {armazem.nomeFantasia && (
                        <span className="cell-sub">{armazem.nomeFantasia}</span>
                      )}
                    </td>
                    <td>{armazem.tipo === 'ARMAZEM' ? 'Armazém' : 'Loja'}</td>
                    <td>
                      <span className="cell-sub cell-sub--inline">{armazem.tipoDocumento}</span>{' '}
                      {mascararDocumento(armazem.tipoDocumento, armazem.documento)}
                    </td>
                    <td>
                      {armazem.cidade}/{armazem.uf}
                    </td>
                    <td>
                      {armazem.supervisorNome ?? '-'}
                      {armazem.supervisorLogin && (
                        <span className="cell-sub">{armazem.supervisorLogin}</span>
                      )}
                    </td>
                    <td className="table__num">{armazem.totalUsuarios}</td>
                    <td>
                      <span className={STATUS_BADGE[armazem.status]}>
                        {STATUS_LABEL[armazem.status]}
                      </span>
                      {armazem.motivoStatus && (
                        <span className="cell-sub">{armazem.motivoStatus}</span>
                      )}
                    </td>
                    <td className="table__actions">
                      <Button
                        variant="secondary"
                        size="sm"
                        iconLeft={<Pencil size={14} aria-hidden="true" />}
                        onClick={() => setFormulario(armazem)}
                      >
                        Editar
                      </Button>
                      {armazem.status === 'ATIVO' ? (
                        <>
                          <Button
                            variant="secondary"
                            size="sm"
                            iconLeft={<Pause size={14} aria-hidden="true" />}
                            onClick={() => abrirMotivo('suspender', armazem)}
                          >
                            Suspender
                          </Button>
                          <Button
                            variant="secondary"
                            size="sm"
                            iconLeft={<Power size={14} aria-hidden="true" />}
                            onClick={() => abrirMotivo('inativar', armazem)}
                          >
                            Inativar
                          </Button>
                        </>
                      ) : (
                        <Button
                          variant="secondary"
                          size="sm"
                          iconLeft={<Play size={14} aria-hidden="true" />}
                          onClick={() => setReativando(armazem)}
                        >
                          Reativar
                        </Button>
                      )}
                      <Button
                        variant="danger"
                        size="sm"
                        iconLeft={<Trash2 size={14} aria-hidden="true" />}
                        onClick={() => setExcluindo(armazem)}
                      >
                        Excluir
                      </Button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {formulario !== undefined && (
        <ArmazemFormModal
          key={formulario?.id ?? 'novo'}
          armazem={formulario}
          onClose={() => setFormulario(undefined)}
        />
      )}

      <Modal
        open={acaoMotivo !== null}
        title={
          acaoMotivo?.tipo === 'suspender' ? 'Suspender acesso' : 'Inativar armazém/loja'
        }
        onClose={() => setAcaoMotivo(null)}
        footer={
          <>
            <Button variant="secondary" onClick={() => setAcaoMotivo(null)} disabled={processandoMotivo}>
              Cancelar
            </Button>
            <Button loading={processandoMotivo} onClick={confirmarMotivo}>
              {acaoMotivo?.tipo === 'suspender' ? 'Suspender' : 'Inativar'}
            </Button>
          </>
        }
      >
        <p>
          Os usuários de <strong>{acaoMotivo?.armazem.nome}</strong> não conseguirão entrar, e as sessões abertas
          serão encerradas na próxima ação. Os dados são mantidos.
        </p>
        <div className="field">
          <label className="field__label" htmlFor="acao-motivo">
            Motivo (exibido ao usuário no login)
          </label>
          <input
            id="acao-motivo"
            className="field__input"
            maxLength={255}
            value={motivo}
            onChange={(e) => setMotivo(e.target.value)}
          />
        </div>
      </Modal>

      <ConfirmDialog
        open={reativando !== null}
        title="Reativar armazém/loja"
        message={`Liberar novamente o acesso de ${reativando?.nome ?? ''}?`}
        confirmLabel="Reativar"
        onConfirm={confirmarReativar}
        onCancel={() => setReativando(null)}
      />

      <ConfirmDialog
        open={excluindo !== null}
        title="Excluir armazém/loja"
        message={`Excluir ${excluindo?.nome ?? ''} e todos os seus usuários? Esta ação não pode ser desfeita. Se quiser apenas bloquear o acesso, use Suspender ou Inativar.`}
        confirmLabel="Excluir"
        onConfirm={confirmarExcluir}
        onCancel={() => setExcluindo(null)}
      />
    </section>
  )
}
