import { Building2, CircleCheck, CirclePause, CirclePower, KeyRound, Pause, Pencil, Play, Plus, Power, Search, Store, Trash2, Users, Warehouse } from 'lucide-react'
import type { LucideIcon } from 'lucide-react'
import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { ApiError } from '../api/client'
import { criarUnidadeDemo, redefinirSenhaSupervisor } from '../api/armazens'
import type { ArmazemResponse, SenhaTemporariaResponse, StatusArmazem } from '../api/authTypes'
import { ArmazemFormModal } from '../components/ArmazemFormModal'
import { Button } from '../components/Button'
import { ConfirmDialog } from '../components/ConfirmDialog'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { Modal } from '../components/Modal'
import { Spinner } from '../components/Spinner'
import { SenhaTemporariaConteudo } from '../components/SenhaTemporariaConteudo'
import { RecordPanelHeader } from '../components/TablePanel'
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

const RESUMO = [
  { status: '', rotulo: 'Total cadastrado', Icone: Building2, tema: 'total' },
  { status: 'ATIVO', rotulo: 'Ativos', Icone: CircleCheck, tema: 'ativo' },
  { status: 'SUSPENSO', rotulo: 'Suspensos', Icone: CirclePause, tema: 'suspenso' },
  { status: 'INATIVO', rotulo: 'Inativos', Icone: CirclePower, tema: 'inativo' },
] as const

export function AdminArmazensPage() {
  const navigate = useNavigate()
  const { showToast } = useToast()
  const query = useArmazens()
  const suspender = useSuspenderArmazem()
  const inativar = useInativarArmazem()
  const reativar = useReativarArmazem()
  const excluir = useExcluirArmazem()

  const [filtro, setFiltro] = useState<'' | StatusArmazem>('')
  const [busca, setBusca] = useState('')
  // undefined = formulario fechado; null = novo; objeto = edicao.
  const [formulario, setFormulario] = useState<ArmazemResponse | null | undefined>(undefined)
  const [acaoMotivo, setAcaoMotivo] = useState<AcaoMotivo | null>(null)
  const [motivo, setMotivo] = useState('')
  const [reativando, setReativando] = useState<ArmazemResponse | null>(null)
  const [excluindo, setExcluindo] = useState<ArmazemResponse | null>(null)
  const [redefinindo, setRedefinindo] = useState<ArmazemResponse | null>(null)
  const [senhaTemporaria, setSenhaTemporaria] = useState<SenhaTemporariaResponse | null>(null)
  const [gerandoSenha, setGerandoSenha] = useState(false)
  const [criandoDemo, setCriandoDemo] = useState(false)
  const [unidadeDemo, setUnidadeDemo] = useState<Awaited<ReturnType<typeof criarUnidadeDemo>> | null>(null)

  const armazens = query.data ?? []
  const termo = normalizarBusca(busca.trim())
  const documentoBuscado = /^[\d./-]+$/.test(termo) ? termo.replace(/\D/g, '') : ''
  const visiveis = armazens.filter((a) => {
    if (filtro && a.status !== filtro) return false
    if (!termo) return true
    return [a.nome, a.nomeFantasia, a.cidade, a.uf, a.slug].some((valor) =>
      valor && normalizarBusca(valor).includes(termo),
    ) || (documentoBuscado !== '' && a.documento.replace(/\D/g, '').includes(documentoBuscado))
  })
  const totais: Record<StatusArmazem, number> = { ATIVO: 0, SUSPENSO: 0, INATIVO: 0 }
  for (const armazem of armazens) totais[armazem.status]++

  function mensagemDe(err: unknown, padrao: string): string {
    return err instanceof ApiError ? err.message : padrao
  }

  async function criarDemonstracao() {
    setCriandoDemo(true)
    try {
      setUnidadeDemo(await criarUnidadeDemo())
      void query.refetch()
    } catch (erro) {
      showToast(mensagemDe(erro, 'Não foi possível criar a unidade de demonstração.'), 'error')
    } finally {
      setCriandoDemo(false)
    }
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

  function fecharRedefinicao() {
    if (gerandoSenha) return
    setSenhaTemporaria(null)
    setRedefinindo(null)
  }

  async function gerarSenha() {
    if (!redefinindo || gerandoSenha) return
    setGerandoSenha(true)
    try {
      setSenhaTemporaria(await redefinirSenhaSupervisor(redefinindo.id))
    } catch (err) {
      showToast(mensagemDe(err, 'Não foi possível redefinir a senha.'), 'error')
    } finally {
      setGerandoSenha(false)
    }
  }

  return (
    <section className="admin-page">
      <header className="admin-hero">
        <div>
          <h1>Armazéns e lojas</h1>
          <p>Gerencie os cadastros e o acesso das unidades ao PonteWMS.</p>
        </div>
        <div className="filters__actions">
          <Button variant="secondary" loading={criandoDemo} onClick={() => void criarDemonstracao()}>
            Criar unidade de demonstração
          </Button>
          <Button iconLeft={<Plus size={18} aria-hidden="true" />} onClick={() => setFormulario(null)}>Nova unidade</Button>
        </div>
      </header>

      <ul className="admin-metrics" aria-label="Resumo das unidades">
        {RESUMO.map(({ status, rotulo, Icone, tema }) => (
          <li className="admin-metric" key={tema}>
            <span className={`admin-metric__icon admin-metric__icon--${tema}`}><Icone size={21} aria-hidden="true" /></span>
            <div>
              <span className="admin-metric__label">{rotulo}</span>
              <strong>{query.isSuccess ? (status ? totais[status] : armazens.length) : '—'}</strong>
            </div>
          </li>
        ))}
      </ul>

      <section className="admin-directory" aria-labelledby="admin-directory-title">
        <RecordPanelHeader title="Unidades cadastradas" titleId="admin-directory-title">
          {query.isSuccess && (
            <span className="record-panel__count" role="status">{visiveis.length} de {armazens.length} {armazens.length === 1 ? 'unidade' : 'unidades'}</span>
          )}
        </RecordPanelHeader>
        <div className="admin-directory__filters">
          <div className="field">
            <label className="field__label" htmlFor="busca-unidade">Buscar unidade</label>
            <div className="admin-search">
              <Search size={18} aria-hidden="true" />
              <input
                id="busca-unidade"
                className="field__input"
                type="search"
                placeholder="Nome, cidade, CPF ou CNPJ"
                value={busca}
                onChange={(e) => setBusca(e.target.value)}
              />
            </div>
          </div>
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
                : 'Nenhuma unidade corresponde à busca e aos filtros.'
            }
          />
        )}

        {query.isSuccess && visiveis.length > 0 && (
          <div className="table-wrapper admin-directory__table">
            <table className="table admin-table">
              <thead>
                <tr>
                  <th>Unidade</th>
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
                    <td className="admin-table__unit">
                      <div className="admin-unit">
                        <span className="admin-unit__icon" aria-hidden="true">
                          {armazem.tipo === 'ARMAZEM' ? <Warehouse size={19} /> : <Store size={19} />}
                        </span>
                        <div>
                          <strong>{armazem.nome}</strong>
                          <span className="cell-sub">
                            {armazem.demonstracao ? 'Ambiente de demonstração' : armazem.tipo === 'ARMAZEM' ? 'Armazém' : 'Loja'}
                            {armazem.nomeFantasia && ` · ${armazem.nomeFantasia}`}
                          </span>
                          {armazem.slug && <a className="cell-sub" href={'/' + armazem.slug + '/login'}
                            target="_blank" rel="noopener noreferrer">/{armazem.slug}/login</a>}
                        </div>
                      </div>
                    </td>
                    <td data-label="Documento">
                      {armazem.demonstracao ? 'Cadastro fictício' : <>
                        <span className="cell-sub cell-sub--inline">{armazem.tipoDocumento}</span>{' '}
                        {mascararDocumento(armazem.tipoDocumento, armazem.documento)}
                      </>}
                    </td>
                    <td data-label="Cidade/UF">
                      {armazem.cidade}/{armazem.uf}
                    </td>
                    <td data-label="Supervisor">
                      {armazem.supervisorNome ?? '-'}
                      {armazem.supervisorLogin && (
                        <span className="cell-sub">{armazem.supervisorLogin}</span>
                      )}
                    </td>
                    <td className="table__num" data-label="Usuários">{armazem.totalUsuarios}</td>
                    <td className="admin-table__status" data-label="Situação">
                      <span className={STATUS_BADGE[armazem.status]}>
                        {STATUS_LABEL[armazem.status]}
                      </span>
                      {armazem.motivoStatus && (
                        <span className="cell-sub">{armazem.motivoStatus}</span>
                      )}
                    </td>
                    <td className="table__actions">
                      <div className="admin-row-actions" role="group" aria-label={`Ações para ${armazem.nome}`}>
                        {!armazem.demonstracao && <AcaoUnidade icon={Pencil} legenda="Editar" onClick={() => setFormulario(armazem)} />}
                        <AcaoUnidade icon={Users} legenda="Usuários" onClick={() => navigate(`/admin/unidades/${armazem.id}/usuarios`)} />
                        {armazem.supervisorLogin && (
                          <AcaoUnidade icon={KeyRound} legenda="Senha" titulo="Redefinir senha do supervisor"
                            onClick={() => setRedefinindo(armazem)} />
                        )}
                        {armazem.status === 'ATIVO' ? (
                          <>
                            <AcaoUnidade icon={Pause} legenda="Suspender" onClick={() => abrirMotivo('suspender', armazem)} />
                            <AcaoUnidade icon={Power} legenda="Inativar" onClick={() => abrirMotivo('inativar', armazem)} />
                          </>
                        ) : (
                          <AcaoUnidade icon={Play} legenda="Reativar" onClick={() => setReativando(armazem)} />
                        )}
                        <AcaoUnidade icon={Trash2} legenda="Excluir" perigo onClick={() => setExcluindo(armazem)} />
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <Modal open={unidadeDemo !== null} title="Unidade de demonstração criada" onClose={() => setUnidadeDemo(null)}>
        {unidadeDemo && <div className="form">
          <SenhaTemporariaConteudo resultado={unidadeDemo.acesso} />
          <p>No primeiro acesso, defina uma nova senha e abra <strong>Roteiro de demonstração</strong>.</p>
          <a className="btn btn--secondary" href={`/${unidadeDemo.unidade.slug}/login`} target="_blank" rel="noreferrer">
            Abrir login da demonstração
          </a>
        </div>}
      </Modal>
      {formulario !== undefined && (
        <ArmazemFormModal
          key={formulario?.id ?? 'novo'}
          armazem={formulario}
          onClose={() => setFormulario(undefined)}
        />
      )}

      <Modal
        open={redefinindo !== null}
        title={senhaTemporaria ? 'Senha temporária gerada' : 'Redefinir senha do supervisor'}
        onClose={fecharRedefinicao}
        footer={senhaTemporaria ? (
          <Button onClick={fecharRedefinicao}>Concluir</Button>
        ) : (
          <>
            <Button variant="secondary" disabled={gerandoSenha} onClick={fecharRedefinicao}>Cancelar</Button>
            <Button loading={gerandoSenha} onClick={gerarSenha}>Gerar senha temporária</Button>
          </>
        )}
      >
        {senhaTemporaria ? (
          <SenhaTemporariaConteudo resultado={senhaTemporaria} />
        ) : (
          <p>O supervisor <strong>{redefinindo?.supervisorLogin}</strong> de <strong>{redefinindo?.nome}</strong> terá as sessões encerradas. No próximo acesso, ele deverá usar a senha temporária e escolher uma nova senha.</p>
        )}
      </Modal>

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

function normalizarBusca(valor: string): string {
  return valor.toLocaleLowerCase('pt-BR').normalize('NFD').replace(/\p{Diacritic}/gu, '')
}

function AcaoUnidade({ icon: Icon, legenda, titulo = legenda, perigo = false, onClick }: {
  icon: LucideIcon
  legenda: string
  titulo?: string
  perigo?: boolean
  onClick: () => void
}) {
  return (
    <button type="button" className={perigo ? 'admin-row-action admin-row-action--danger' : 'admin-row-action'}
      title={titulo} aria-label={titulo} onClick={onClick}>
      <Icon size={17} aria-hidden="true" />
      <span>{legenda}</span>
    </button>
  )
}
