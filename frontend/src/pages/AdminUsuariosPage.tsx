import { useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, History, KeyRound, Pause, Pencil, Plus, UserCheck, UserRoundX, Users } from 'lucide-react'
import { useState } from 'react'
import type { FormEvent } from 'react'
import { Link, Navigate, useParams } from 'react-router-dom'
import { alterarSituacaoOperador, buscarUnidade, criarOperador, editarMeuAcesso, editarOperador, listarUsuariosDaUnidade, redefinirSenhaOperador } from '../api/admin'
import { podeGerenciarUsuarios } from '../api/authTypes'
import type { PermissaoTela, SenhaTemporariaResponse, StatusArmazem, UsuarioUnidade } from '../api/authTypes'
import { ApiError } from '../api/client'
import { useAuth } from '../auth/AuthContext'
import { PERMISSOES_OPERACIONAIS, temPermissaoTela } from '../auth/permissoesTelas'
import { Button } from '../components/Button'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { LicencasDaUnidade } from '../components/LicencasDaUnidade'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { SenhaTemporariaConteudo } from '../components/SenhaTemporariaConteudo'
import { Spinner } from '../components/Spinner'
import { RecordPanelHeader } from '../components/TablePanel'
import { useToast } from '../hooks/useToast'

type Acao = { tipo: 'criar' } | { tipo: 'editar' | 'senha' | 'meu-acesso'; usuario: UsuarioUnidade }
  | { tipo: 'situacao'; usuario: UsuarioUnidade; status: StatusArmazem }

const ROTULO_SITUACAO = { ATIVO: 'Ativar', INATIVO: 'Inativar', SUSPENSO: 'Suspender' } as const

export function AdminUsuariosPage() {
  const id = Number(useParams().id)
  return Number.isSafeInteger(id) && id > 0 ? <UsuariosDaUnidade key={id} id={id} /> : <Navigate to="/admin/unidades" replace />
}

export function UsuariosOperacionaisPage() {
  const { usuario } = useAuth()
  return podeGerenciarUsuarios(usuario) ? <UsuariosDaUnidade /> : <Navigate to="/" replace />
}

function UsuariosDaUnidade({ id }: { id?: number }) {
  const { usuario: ator, sair } = useAuth()
  const modoAdmin = id !== undefined
  const podeDelegar = modoAdmin || ator?.perfil === 'SUPERVISOR'
  const queryClient = useQueryClient()
  const { showToast } = useToast()
  const unidade = useQuery({ queryKey: ['admin', 'unidade', id], queryFn: () => buscarUnidade(id!), enabled: modoAdmin })
  const queryKey = modoAdmin ? ['admin', 'usuarios', id] : ['unidade', ator?.armazemId, 'usuarios']
  const usuarios = useQuery({ queryKey, queryFn: () => listarUsuariosDaUnidade(id), enabled: !modoAdmin || unidade.isSuccess })
  const [acao, setAcao] = useState<Acao | null>(null)
  const [resultado, setResultado] = useState<SenhaTemporariaResponse | null>(null)
  const [enviando, setEnviando] = useState(false)
  const [erro, setErro] = useState('')
  const [nome, setNome] = useState('')
  const [login, setLogin] = useState('')
  const [gestao, setGestao] = useState(false)
  const [separador, setSeparador] = useState(false)
  const [conferente, setConferente] = useState(false)
  const [telas, setTelas] = useState<PermissaoTela[]>([])
  const [motivo, setMotivo] = useState('')

  function abrir(novaAcao: Acao) {
    const editando = novaAcao.tipo === 'editar' || novaAcao.tipo === 'meu-acesso' ? novaAcao.usuario : null
    setErro('')
    setNome(editando?.nome ?? '')
    setLogin(editando?.login ?? '')
    setGestao(editando?.gerenciaUsuarios ?? false)
    setSeparador(editando?.funcaoSeparador ?? false)
    setConferente(editando?.funcaoConferente ?? false)
    setTelas(editando?.permissoesTelas ?? [])
    setMotivo(novaAcao.tipo === 'situacao' ? novaAcao.usuario.motivoSuspensao ?? '' : '')
    setResultado(null)
    setAcao(novaAcao)
  }

  function fechar() {
    if (enviando) return
    setResultado(null)
    setAcao(null)
  }

  function alterarPermissao(permissao: PermissaoTela, marcada: boolean) {
    setTelas((atuais) => {
      if (!marcada) {
        return atuais.filter((tela) => tela !== permissao
          && (permissao !== 'ESTRATEGIAS' || tela !== 'ESTRATEGIAS_EDITAR'))
      }
      if (permissao === 'ESTRATEGIAS_EDITAR') {
        return [...new Set<PermissaoTela>([...atuais, 'ESTRATEGIAS', permissao])]
      }
      return [...atuais, permissao]
    })
  }

  async function confirmar(evento?: FormEvent) {
    evento?.preventDefault()
    if (!acao || enviando) return
    setErro('')
    setEnviando(true)
    try {
      const cadastro = { nome: nome.trim(), login: login.trim(), gerenciaUsuarios: podeDelegar ? gestao : undefined,
        permissoesTelas: podeDelegar ? telas : undefined, funcaoSeparador: separador, funcaoConferente: conferente }
      switch (acao.tipo) {
        case 'criar':
          setResultado(await criarOperador(id, cadastro))
          break
        case 'meu-acesso': {
          const atualizacao = await editarMeuAcesso(telas, separador, conferente)
          setAcao(null)
          if (atualizacao.reautenticar) {
            sair('Permissões atualizadas. Entre novamente para continuar.')
            return
          }
          showToast('Suas funções operacionais foram atualizadas.', 'success')
          break
        }
        case 'editar':
          await editarOperador(id, acao.usuario.id, cadastro)
          showToast('Cadastro do usuário atualizado.', 'success')
          setAcao(null)
          break
        case 'senha':
          setResultado(await redefinirSenhaOperador(id, acao.usuario.id))
          break
        case 'situacao':
          await alterarSituacaoOperador(id, acao.usuario.id, acao.status, motivo.trim())
          showToast('Situação do usuário atualizada.', 'success')
          setAcao(null)
          break
      }
      void queryClient.invalidateQueries({ queryKey })
      void queryClient.invalidateQueries({ queryKey: ['admin', 'armazens'] })
      void queryClient.invalidateQueries({ queryKey: ['admin', 'historico'] })
    } catch (falha) {
      setErro(falha instanceof ApiError ? falha.violations[0]?.message ?? falha.message : 'Não foi possível concluir a ação.')
    } finally {
      setEnviando(false)
    }
  }

  if (modoAdmin && unidade.isLoading) return <Spinner label="Carregando unidade..." />
  if (modoAdmin && unidade.isError) return <ErrorState message="Não foi possível carregar esta unidade." onRetry={() => unidade.refetch()} />
  if (!modoAdmin && usuarios.error instanceof ApiError && usuarios.error.status === 403) {
    return <ErrorState message="Seu usuário precisa de autorização do supervisor para acessar esta tela." />
  }

  const proprioAcesso = acao?.tipo === 'meu-acesso'
  const cadastroAberto = acao?.tipo === 'criar' || acao?.tipo === 'editar' || proprioAcesso
  const suspensaoAberta = acao?.tipo === 'situacao' && acao.status === 'SUSPENSO'
  const tituloAcao = acao?.tipo === 'situacao' ? `${ROTULO_SITUACAO[acao.status]} operador`
    : proprioAcesso ? 'Editar meu acesso' : acao?.tipo === 'editar' ? 'Editar operador'
      : acao?.tipo === 'senha' ? 'Redefinir senha' : 'Novo operador'

  return (
    <section className="admin-page">
      {modoAdmin ? (
        <PageHeader title="Usuários da unidade" description={unidade.data?.nome} icon={Users} highlight>
          <Link className="btn btn--secondary" to="/admin/unidades"><ArrowLeft size={16} aria-hidden="true" /> Unidades</Link>
          <Button iconLeft={<Plus size={18} aria-hidden="true" />} onClick={() => abrir({ tipo: 'criar' })}>Novo operador</Button>
        </PageHeader>
      ) : (
        <header className="admin-hero">
          <div><h1>Usuários da unidade</h1><p>{ator?.armazemNome}</p></div>
          <Button iconLeft={<Plus size={18} aria-hidden="true" />} onClick={() => abrir({ tipo: 'criar' })}>Novo operador</Button>
        </header>
      )}
      <LicencasDaUnidade unidadeId={id} unidadeAtual={ator?.armazemId} />
      <section className="admin-directory" aria-labelledby="usuarios-unidade-titulo">
        <RecordPanelHeader title="Contas cadastradas" titleId="usuarios-unidade-titulo">
          {modoAdmin && <Link className="admin-inline-link" to={`/admin/historico?unidadeId=${id}`}><History size={16} aria-hidden="true" /> Histórico da unidade</Link>}
        </RecordPanelHeader>
        {usuarios.isLoading && <Spinner label="Carregando usuários..." />}
        {usuarios.isError && <ErrorState message="Não foi possível carregar os usuários." onRetry={() => usuarios.refetch()} />}
        {usuarios.data?.length === 0 && <EmptyState title="Nenhum usuário nesta unidade" />}
        {!!usuarios.data?.length && <div className="table-wrapper admin-directory__table">
          <table className="table admin-table">
            <thead><tr><th>Nome e login</th><th>Perfil</th><th>Situação</th><th>Último acesso</th><th>Ações</th></tr></thead>
            <tbody>{usuarios.data.map((usuario) => (
              <tr key={usuario.id}>
                <td className="admin-table__unit"><strong>{usuario.nome}</strong><span className="cell-sub">{usuario.login}</span></td>
                <td data-label="Perfil">
                  {usuario.perfil === 'SUPERVISOR' ? 'Supervisor titular' : usuario.gerenciaUsuarios ? 'Supervisor delegado' : 'Operador'}
                  <span className="cell-sub">{usuario.perfil === 'SUPERVISOR' && usuario.permissoesTelas.length === PERMISSOES_OPERACIONAIS.length ? 'Todas as telas operacionais'
                    : `${usuario.permissoesTelas?.length ?? 0} de ${PERMISSOES_OPERACIONAIS.length} permissões`}</span>
                  {(usuario.funcaoSeparador || usuario.funcaoConferente) && <span className="cell-sub">
                    {[usuario.funcaoSeparador && 'Separador', usuario.funcaoConferente && 'Conferente'].filter(Boolean).join(' · ')}
                  </span>}
                </td>
                <td data-label="Situação">
                  <span className={`badge ${usuario.ativo ? 'badge--success' : usuario.motivoSuspensao ? 'badge--warning' : 'badge--neutral'}`}>
                    {usuario.ativo ? 'Ativo' : usuario.motivoSuspensao ? 'Suspenso' : 'Inativo'}
                  </span>
                  {usuario.motivoSuspensao && <span className="cell-sub">{usuario.motivoSuspensao}</span>}
                  {usuario.trocaSenhaObrigatoria && <span className="cell-sub">Troca de senha pendente</span>}
                </td>
                <td data-label="Último acesso">{usuario.ultimoLoginEm ? new Date(usuario.ultimoLoginEm).toLocaleString('pt-BR') : '—'}</td>
                <td className="table__actions">
                  {usuario.id === ator?.id && usuario.perfil === 'SUPERVISOR' ? (
                    <button className="admin-row-action" type="button" onClick={() => abrir({ tipo: 'meu-acesso', usuario })}>
                      <Pencil size={17} aria-hidden="true" /><span>Editar meu acesso</span>
                    </button>
                  ) : usuario.perfil === 'OPERADOR' && usuario.id !== ator?.id && (podeDelegar || (!usuario.gerenciaUsuarios
                    && usuario.permissoesTelas.every((tela) => temPermissaoTela(ator, tela)))) ? <div className="admin-row-actions" role="group" aria-label={`Ações para ${usuario.nome}`}>
                    <button className="admin-row-action" type="button" onClick={() => abrir({ tipo: 'editar', usuario })}>
                      <Pencil size={17} aria-hidden="true" /><span>Editar</span>
                    </button>
                    <button className="admin-row-action" type="button" title="Redefinir senha do operador" onClick={() => abrir({ tipo: 'senha', usuario })}>
                      <KeyRound size={17} aria-hidden="true" /><span>Senha</span>
                    </button>
                    {(usuario.ativo || usuario.motivoSuspensao) && <button className="admin-row-action" type="button" onClick={() => abrir({ tipo: 'situacao', usuario, status: 'SUSPENSO' })}>
                      <Pause size={17} aria-hidden="true" /><span>Suspender</span>
                    </button>}
                    {(usuario.ativo || usuario.motivoSuspensao) && <button className="admin-row-action" type="button"
                      onClick={() => abrir({ tipo: 'situacao', usuario, status: 'INATIVO' })}>
                      <UserRoundX size={17} aria-hidden="true" /><span>Inativar</span>
                    </button>}
                    {!usuario.ativo && <button className="admin-row-action" type="button"
                      onClick={() => abrir({ tipo: 'situacao', usuario, status: 'ATIVO' })}>
                      <UserCheck size={17} aria-hidden="true" /><span>Ativar</span>
                    </button>}
                  </div> : <span className="cell-sub">{usuario.id === ator?.id ? 'Sua conta' : modoAdmin ? 'Senha nas ações da unidade' : 'Conta protegida'}</span>}
                </td>
              </tr>
            ))}</tbody>
          </table>
        </div>}
      </section>

      <Modal open={acao !== null} title={resultado ? 'Senha temporária gerada' : tituloAcao} onClose={fechar}
        footer={resultado ? <Button onClick={fechar}>Concluir</Button> : <>
          <Button variant="secondary" disabled={enviando} onClick={fechar}>Cancelar</Button>
          {cadastroAberto || suspensaoAberta ? <Button type="submit" form="acao-operador" loading={enviando}>{proprioAcesso ? 'Salvar meu acesso' : cadastroAberto ? 'Salvar cadastro' : 'Suspender operador'}</Button>
            : <Button loading={enviando} onClick={() => void confirmar()}>{acao?.tipo === 'senha' ? 'Gerar senha temporária' : tituloAcao}</Button>}
        </>}>
        {erro && <p className="auth-alert auth-alert--danger" role="alert">{erro}</p>}
        {resultado ? <SenhaTemporariaConteudo resultado={resultado} /> : cadastroAberto ? (
          <form className="form" id="acao-operador" onSubmit={confirmar}>
            {!proprioAcesso && <>
              <div className="field"><label className="field__label" htmlFor="operador-nome">Nome</label>
              <input className="field__input" id="operador-nome" value={nome} onChange={(e) => setNome(e.target.value)} maxLength={150} required /></div>
            <div className="field"><label className="field__label" htmlFor="operador-login">Login</label>
              <input className="field__input" id="operador-login" value={login} onChange={(e) => setLogin(e.target.value)} minLength={3} maxLength={60} required /></div>
            </>}
            <fieldset className="admin-screen-permissions">
              <legend>Funções operacionais</legend>
              <p className="field__hint">Incluem a conta nos rankings do dashboard.</p>
              <div className="admin-screen-permissions__grid">
                <label className="admin-screen-permissions__option">
                  <input type="checkbox" checked={separador} onChange={(e) => setSeparador(e.target.checked)} />
                  <span>Separador</span>
                </label>
                <label className="admin-screen-permissions__option">
                  <input type="checkbox" checked={conferente} onChange={(e) => setConferente(e.target.checked)} />
                  <span>Conferente</span>
                </label>
              </div>
            </fieldset>
            {podeDelegar && !proprioAcesso && <label className="admin-permission-option">
              <input type="checkbox" checked={gestao} onChange={(e) => setGestao(e.target.checked)} />
              <span><strong>Permitir gestão de usuários</strong><span className="cell-sub">A pessoa poderá administrar os operadores comuns desta unidade.</span></span>
            </label>}
            {podeDelegar ? (
              <fieldset className="admin-screen-permissions">
                <legend>Permissões operacionais</legend>
                {proprioAcesso && <p className="field__hint">A gestão de usuários permanece disponível. Ao mudar as permissões, entre novamente para continuar.</p>}
                <p className="field__hint">Ao liberar Alterar estratégias, o acesso à tela Estratégias também é liberado.</p>
                <div className="admin-screen-permissions__grid">
                  {PERMISSOES_OPERACIONAIS.map(({ permissao, nome: rotulo }) => (
                    <label className="admin-screen-permissions__option" key={permissao}>
                      <input type="checkbox" checked={telas.includes(permissao)}
                        onChange={(e) => alterarPermissao(permissao, e.target.checked)} />
                      <span>{rotulo}</span>
                    </label>
                  ))}
                </div>
              </fieldset>
            ) : <p>O supervisor titular define as permissões operacionais desta conta.</p>}
            {acao?.tipo === 'criar' && <p>O operador receberá uma senha temporária e precisará trocá-la no primeiro acesso.</p>}
          </form>
        ) : suspensaoAberta ? (
          <form className="form" id="acao-operador" onSubmit={confirmar}>
            <p>O acesso de <strong>{acao.usuario.nome}</strong> será interrompido e a advertência será exibida no login.</p>
            <div className="field"><label className="field__label" htmlFor="operador-advertencia">Advertência</label>
              <textarea className="field__input" id="operador-advertencia" rows={3} value={motivo} onChange={(e) => setMotivo(e.target.value)} maxLength={255} required /></div>
          </form>
        ) : acao && <p>{acao.tipo === 'senha' ? 'A senha anterior e as sessões abertas serão invalidadas.'
          : acao.tipo === 'situacao' && acao.status === 'INATIVO' ? 'Esta conta perderá o acesso e as sessões abertas serão encerradas.' : 'Esta conta voltará a ter acesso quando a unidade estiver ativa.'} <strong>{acao.usuario.nome}</strong></p>}
      </Modal>
    </section>
  )
}
