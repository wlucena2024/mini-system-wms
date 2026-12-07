import { ArrowUpRight, ClipboardCopy, Ellipsis, FlaskConical, History, KeyRound, Pause, Pencil, Play, Plus, Power, Search, Store, Trash2, Users, Warehouse } from 'lucide-react'
import { useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { ApiError } from '../api/client'
import { criarUnidadeDemo, redefinirSenhaSupervisor } from '../api/armazens'
import type { ArmazemResponse, SenhaTemporariaResponse } from '../api/authTypes'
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
import { classeSituacaoUnidade, rotulosUnidade, unidadePrecisaAtencao } from '../utils/admin'
import { mascararDocumento } from '../utils/documento.ts'
import { PageHeader } from '../components/PageHeader'

type AcaoMotivo = { tipo: 'suspender' | 'inativar'; armazem: ArmazemResponse }

export function AdminArmazensPage() {
  const [params, setParams] = useSearchParams()
  const { showToast } = useToast()
  const query = useArmazens()
  const suspender = useSuspenderArmazem()
  const inativar = useInativarArmazem()
  const reativar = useReativarArmazem()
  const excluir = useExcluirArmazem()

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
  const [acoesId, setAcoesId] = useState<number | null>(null)

  const armazens = query.data ?? []
  const emAcoes = armazens.find((item) => item.id === acoesId)
  const loginUnidade = emAcoes?.slug ? `/${emAcoes.slug}/login` : null
  const situacaoParam = params.get('status')
  const situacao = situacaoParam === 'ATIVO' || situacaoParam === 'SUSPENSO' || situacaoParam === 'INATIVO' ? situacaoParam : ''
  const tipoParam = params.get('tipo')
  const tipo = tipoParam === 'ARMAZEM' || tipoParam === 'LOJA' ? tipoParam : ''
  const ambienteParam = params.get('ambiente')
  const ambiente = ambienteParam === 'demo' || ambienteParam === 'operacao' ? ambienteParam : ''
  const filtroAtencao = params.get('atencao') === '1'
  const idParam = Number(params.get('unidade'))
  const idFiltrado = Number.isSafeInteger(idParam) && idParam > 0 ? idParam : null
  const novoPorAtalho = params.get('acao') === 'nova'
  const termo = normalizarBusca(busca.trim())
  const documentoBuscado = /^[\d./-]+$/.test(termo) ? termo.replace(/\D/g, '') : ''
  const visiveis = armazens.filter((a) => {
    if (situacao && a.status !== situacao) return false
    if (tipo && a.tipo !== tipo) return false
    if (ambiente && (ambiente === 'demo') !== !!a.demonstracao) return false
    if (idFiltrado !== null && a.id !== idFiltrado) return false
    if (filtroAtencao && !unidadePrecisaAtencao(a)) return false
    if (!termo) return true
    return [a.nome, a.nomeFantasia, a.cidade, a.uf, a.slug, a.supervisorNome, a.supervisorLogin].some((valor) =>
      valor && normalizarBusca(valor).includes(termo),
    ) || (documentoBuscado !== '' && a.documento.replace(/\D/g, '').includes(documentoBuscado))
  })

  function alterarFiltro(chave: string, valor: string) {
    const novos = new URLSearchParams(params)
    if (valor) novos.set(chave, valor)
    else novos.delete(chave)
    setParams(novos, { replace: true })
  }

  function abrirAcao(acao: () => void) {
    setAcoesId(null)
    acao()
  }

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
      <PageHeader title="Armazéns e lojas" icon={Warehouse} description="Gerencie os cadastros e o acesso das unidades." highlight>
        <Button variant="secondary" iconLeft={<FlaskConical size={17} />} loading={criandoDemo} onClick={() => void criarDemonstracao()}>
          Criar unidade de demonstração
        </Button>
        <Button iconLeft={<Plus size={18} aria-hidden="true" />} onClick={() => setFormulario(null)}>Nova unidade</Button>
      </PageHeader>

      <section className="admin-directory" aria-labelledby="admin-directory-title">
        <RecordPanelHeader title="Unidades cadastradas" titleId="admin-directory-title">
          {query.isSuccess && (
            <span className="record-panel__count" role="status">{visiveis.length} de {armazens.length} {armazens.length === 1 ? 'unidade' : 'unidades'}</span>
          )}
        </RecordPanelHeader>
        <div className="admin-directory__filters admin-directory__filters--units">
          <div className="field">
            <label className="field__label" htmlFor="busca-unidade">Buscar unidade</label>
            <div className="admin-search">
              <Search size={18} aria-hidden="true" />
              <input
                id="busca-unidade"
                className="field__input"
                type="search"
                placeholder="Nome, cidade, supervisor ou documento"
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
              value={situacao}
              onChange={(e) => alterarFiltro('status', e.target.value)}
            >
              <option value="">Todas</option>
              <option value="ATIVO">Ativos</option>
              <option value="SUSPENSO">Suspensos</option>
              <option value="INATIVO">Inativos</option>
            </select>
          </div>
          <label className="field"><span className="field__label">Tipo</span>
            <select className="field__input" value={tipo} onChange={(e) => alterarFiltro('tipo', e.target.value)}>
              <option value="">Todos</option><option value="ARMAZEM">Armazém</option><option value="LOJA">Loja</option>
            </select>
          </label>
          <label className="field"><span className="field__label">Ambiente</span>
            <select className="field__input" value={ambiente} onChange={(e) => alterarFiltro('ambiente', e.target.value)}>
              <option value="">Todos</option><option value="operacao">Operação</option><option value="demo">Demonstração</option>
            </select>
          </label>
          {(termo || situacao || tipo || ambiente || filtroAtencao || idFiltrado !== null) && <div className="admin-directory__reset">
            {filtroAtencao && <span className="badge badge--warning">Unidades que precisam de atenção</span>}
            {idFiltrado !== null && <span className="badge badge--neutral">Unidade #{idFiltrado}</span>}
            <Button variant="ghost" size="sm" onClick={() => { setBusca(''); setParams({}, { replace: true }) }}>Limpar filtros</Button>
          </div>}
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
            <table className="table admin-table admin-table--units" role="table">
              <thead>
                <tr>
                  <th>Unidade</th>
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
                            {armazem.tipo === 'ARMAZEM' ? 'Armazém' : 'Loja'} · {armazem.cidade}/{armazem.uf}
                            {armazem.nomeFantasia && armazem.nomeFantasia !== armazem.nome && ` · ${armazem.nomeFantasia}`}
                          </span>
                          {armazem.demonstracao ? <span className="badge badge--info">Demonstração</span>
                            : <span className="cell-sub">{armazem.tipoDocumento} {mascararDocumento(armazem.tipoDocumento, armazem.documento)}</span>}
                        </div>
                      </div>
                    </td>
                    <td data-label="Supervisor">
                      {armazem.supervisorNome ?? '-'}
                      {armazem.supervisorLogin && (
                        <span className="cell-sub">{armazem.supervisorLogin}</span>
                      )}
                    </td>
                    <td className="table__num" data-label="Usuários">{armazem.totalUsuarios}</td>
                    <td className="admin-table__status" data-label="Situação">
                      <span className={classeSituacaoUnidade[armazem.status]}>
                        {rotulosUnidade[armazem.status]}
                      </span>
                      {armazem.motivoStatus && (
                        <span className="cell-sub">{armazem.motivoStatus}</span>
                      )}
                    </td>
                    <td className="table__actions">
                      <div className="admin-row-actions" role="group" aria-label={`Ações para ${armazem.nome}`}>
                        <Link className="btn btn--secondary btn--sm" to={`/admin/unidades/${armazem.id}/usuarios`}
                          aria-label={`Usuários de ${armazem.nome}`}><Users size={16} aria-hidden="true" /> Usuários</Link>
                        <Button variant="ghost" size="sm" iconLeft={<Ellipsis size={18} aria-hidden="true" />}
                          aria-label={`Mais ações para ${armazem.nome}`} onClick={() => setAcoesId(armazem.id)}>Mais ações</Button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <Modal open={!!emAcoes} title={emAcoes?.nome ?? 'Ações da unidade'} onClose={() => setAcoesId(null)}>
        {emAcoes && <div className="form admin-unit-actions">
          <div><span className={classeSituacaoUnidade[emAcoes.status]}>{rotulosUnidade[emAcoes.status]}</span></div>
          {loginUnidade && <div className="form admin-unit-actions__access">
            <label className="field"><span className="field__label">Endereço de acesso</span>
              <input className="field__input" readOnly value={new URL(loginUnidade, window.location.origin).href}
                onFocus={(e) => e.target.select()} />
            </label>
            <div className="filters__actions">
              <a className="btn btn--secondary btn--sm" href={loginUnidade} target="_blank" rel="noreferrer">
                <ArrowUpRight size={16} aria-hidden="true" /> Abrir login
              </a>
              <Button variant="secondary" size="sm" iconLeft={<ClipboardCopy size={16} aria-hidden="true" />}
                onClick={async () => {
                  try {
                    await navigator.clipboard.writeText(new URL(loginUnidade, window.location.origin).href)
                    showToast('Link da unidade copiado.', 'success')
                  } catch {
                    showToast('Selecione e copie o endereço no campo.', 'error')
                  }
                }}>Copiar link</Button>
            </div>
          </div>}
          <div className="admin-unit-actions__list">
            {!emAcoes.demonstracao && <Button variant="ghost" iconLeft={<Pencil size={17} />}
              onClick={() => abrirAcao(() => setFormulario(emAcoes))}>Editar cadastro</Button>}
            <Link className="btn btn--ghost" to={`/admin/historico?unidadeId=${emAcoes.id}`}><History size={17} /> Ver histórico</Link>
            {emAcoes.supervisorLogin && <Button variant="ghost" iconLeft={<KeyRound size={17} />}
              onClick={() => abrirAcao(() => setRedefinindo(emAcoes))}>Redefinir senha do supervisor</Button>}
            {emAcoes.status === 'ATIVO' ? <>
              <Button variant="ghost" iconLeft={<Pause size={17} />} onClick={() => abrirAcao(() => abrirMotivo('suspender', emAcoes))}>Suspender acesso</Button>
              <Button variant="ghost" iconLeft={<Power size={17} />} onClick={() => abrirAcao(() => abrirMotivo('inativar', emAcoes))}>Inativar unidade</Button>
            </> : <Button variant="ghost" iconLeft={<Play size={17} />} onClick={() => abrirAcao(() => setReativando(emAcoes))}>Reativar acesso</Button>}
            <Button className="admin-unit-actions__danger" variant="ghost" iconLeft={<Trash2 size={17} />}
              onClick={() => abrirAcao(() => setExcluindo(emAcoes))}>Excluir unidade</Button>
          </div>
        </div>}
      </Modal>

      <Modal open={unidadeDemo !== null} title="Unidade de demonstração criada" onClose={() => setUnidadeDemo(null)}>
        {unidadeDemo && <div className="form">
          <SenhaTemporariaConteudo resultado={unidadeDemo.acesso} />
          <p>No primeiro acesso, defina uma nova senha e abra <strong>Roteiro de demonstração</strong>.</p>
          <a className="btn btn--secondary" href={`/${unidadeDemo.unidade.slug}/login`} target="_blank" rel="noreferrer">
            Abrir login da demonstração
          </a>
        </div>}
      </Modal>
      {(formulario !== undefined || novoPorAtalho) && (
        <ArmazemFormModal
          key={formulario?.id ?? 'novo'}
          armazem={formulario ?? null}
          onClose={() => {
            setFormulario(undefined)
            if (novoPorAtalho) alterarFiltro('acao', '')
          }}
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
