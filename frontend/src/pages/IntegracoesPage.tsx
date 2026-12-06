import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowDownLeft, ArrowUpRight, BookOpen, ClipboardList, Copy, KeyRound, Pencil, Plug, Plus, ShieldOff, Trash2 } from 'lucide-react'
import { useState } from 'react'
import type { FormEvent, ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { buscarLog, criarCredencial, editarCredencial, ESCOPOS_INTEGRACAO, EVENTOS_INTEGRACAO, excluirDestino, listarCredenciais,
  listarDestinos, listarLogs, listarTransportadorasIntegracao, revogarCredencial, salvarDestino } from '../api/integracoes'
import { buildUrl } from '../api/client'
import type { CredencialIntegracao, DestinoIntegracao, DestinoIntegracaoRequest, DirecaoIntegracao, EscopoIntegracao, EventoIntegracao } from '../api/integracoes'
import { useAuth } from '../auth/AuthContext'
import { ROTA_DOCUMENTACAO_INTEGRACAO, ROTA_INTEGRACOES } from '../auth/permissoesTelas'
import { Button } from '../components/Button'
import { ConfirmDialog } from '../components/ConfirmDialog'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { Spinner } from '../components/Spinner'
import { TablePanel } from '../components/TablePanel'
import { useToast } from '../hooks/useToast'
import './IntegracoesPage.css'

const formatoData = new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short', timeStyle: 'short' })
const chaveDestinos = ['integracoes', 'destinos'] as const
const chaveCredenciais = ['integracoes', 'credenciais'] as const

function mensagem(erro: unknown) {
  return erro instanceof Error ? erro.message : 'Não foi possível concluir a operação.'
}

function alternar<T>(lista: T[], valor: T, marcado: boolean) {
  return marcado ? [...lista, valor] : lista.filter((item) => item !== valor)
}

function Selecao<T extends string>({ title, opcoes, selecionados, onChange }: {
  title: string
  opcoes: Record<T, string>
  selecionados: T[]
  onChange: (dados: T[]) => void
}) {
  return <fieldset className="integracao-opcoes">
    <legend>{title}</legend>
    {(Object.keys(opcoes) as T[]).map((id) => <label key={id}>
      <input type="checkbox" checked={selecionados.includes(id)}
        onChange={(e) => onChange(alternar(selecionados, id, e.target.checked))} />
      {opcoes[id]}
    </label>)}
  </fieldset>
}

const destinoNovo: DestinoIntegracaoRequest = {
  nome: '', url: '', metodo: 'POST', contentType: 'application/json', autenticacao: 'NENHUMA',
  usuario: null, eventos: [], ativo: true,
}

function DestinoDialog({ destino, onClose }: { destino: DestinoIntegracao | null; onClose: () => void }) {
  const cache = useQueryClient()
  const { showToast } = useToast()
  const [dados, setDados] = useState<DestinoIntegracaoRequest>(() => destino ? {
    nome: destino.nome, url: destino.url, metodo: destino.metodo, contentType: destino.contentType,
    autenticacao: destino.autenticacao, usuario: destino.usuario, eventos: destino.eventos, ativo: destino.ativo,
  } : destinoNovo)
  const salvar = useMutation({
    gcTime: 0,
    mutationFn: () => salvarDestino(destino?.id, { ...dados,
      usuario: dados.autenticacao === 'BASIC' ? dados.usuario : null,
      segredo: dados.autenticacao === 'NENHUMA' ? undefined : dados.segredo || undefined,
    }),
    onSuccess: () => {
      void cache.invalidateQueries({ queryKey: chaveDestinos })
      showToast('Destino salvo.', 'success')
      onClose()
    },
  })

  function campo<K extends keyof DestinoIntegracaoRequest>(chave: K, valor: DestinoIntegracaoRequest[K]) {
    setDados((atual) => ({ ...atual, [chave]: valor }))
  }

  function enviar(evento: FormEvent) {
    evento.preventDefault()
    salvar.mutate()
  }

  const podeManterSegredo = destino?.segredoConfigurado && destino.autenticacao === dados.autenticacao
  return <Modal open size="wide" title={destino ? 'Editar destino de saída' : 'Novo destino de saída'}
    onClose={() => { if (!salvar.isPending) onClose() }} footer={<>
      <Button variant="secondary" onClick={onClose} disabled={salvar.isPending}>Voltar</Button>
      <Button type="submit" form="integracao-destino" loading={salvar.isPending} disabled={!dados.eventos.length}>Salvar destino</Button>
    </>}>
    <form className="form" id="integracao-destino" onSubmit={enviar}>
      <div className="integracao-form-grid">
        <label className="field"><span className="field__label">Nome da API</span>
          <input className="field__input" required maxLength={100} value={dados.nome} onChange={(e) => campo('nome', e.target.value)} />
        </label>
        <label className="field"><span className="field__label">URL HTTPS</span>
          <input className="field__input" type="url" required maxLength={1024} value={dados.url}
            onChange={(e) => campo('url', e.target.value)} placeholder="https://erp.exemplo.com/webhook" />
        </label>
        <label className="field"><span className="field__label">Método</span>
          <select className="field__input" value={dados.metodo}
            onChange={(e) => campo('metodo', e.target.value as DestinoIntegracaoRequest['metodo'])}>
            <option>POST</option><option>PUT</option><option>PATCH</option>
          </select>
        </label>
        <label className="field"><span className="field__label">Content-Type</span>
          <input className="field__input" required maxLength={160} list="integracao-content-types"
            value={dados.contentType} onChange={(e) => campo('contentType', e.target.value)} />
          <datalist id="integracao-content-types"><option value="application/json" /><option value="application/x-www-form-urlencoded" /></datalist>
        </label>
        <label className="field"><span className="field__label">Autenticação</span>
          <select className="field__input" value={dados.autenticacao}
            onChange={(e) => campo('autenticacao', e.target.value as DestinoIntegracaoRequest['autenticacao'])}>
            <option value="NENHUMA">Sem autenticação</option><option value="BASIC">Basic</option><option value="BEARER">Bearer</option>
          </select>
        </label>
        {dados.autenticacao === 'BASIC' && <label className="field"><span className="field__label">Usuário</span>
          <input className="field__input" autoComplete="off" required maxLength={120} value={dados.usuario ?? ''}
            onChange={(e) => campo('usuario', e.target.value)} />
        </label>}
        {dados.autenticacao !== 'NENHUMA' && <label className="field">
          <span className="field__label">{dados.autenticacao === 'BASIC' ? 'Senha' : 'Token Bearer'}</span>
          <input className="field__input" type="password" autoComplete="new-password" maxLength={2048}
            required={!podeManterSegredo} value={dados.segredo ?? ''}
            placeholder={podeManterSegredo ? 'Preencha para substituir' : undefined} onChange={(e) => campo('segredo', e.target.value)} />
        </label>}
      </div>
      <Selecao<EventoIntegracao> title="Eventos enviados" opcoes={EVENTOS_INTEGRACAO}
        selecionados={dados.eventos} onChange={(eventos) => campo('eventos', eventos)} />
      <label className="integracao-check"><input type="checkbox" checked={dados.ativo}
        onChange={(e) => campo('ativo', e.target.checked)} /> Ativar envios para este destino</label>
      {salvar.error && <p role="alert" className="state--error">{mensagem(salvar.error)}</p>}
    </form>
  </Modal>
}

function CredencialDialog({ credencial, onClose }: { credencial: CredencialIntegracao | null; onClose: () => void }) {
  const cache = useQueryClient()
  const { showToast } = useToast()
  const [nome, setNome] = useState(credencial?.nome ?? '')
  const [escopos, setEscopos] = useState<EscopoIntegracao[]>(credencial?.escopos ?? [])
  const [busca, setBusca] = useState('')
  const [transportadora, setTransportadora] = useState<{ id: number; nome: string }>()
  const rastreio = escopos.includes('RASTREIO')
  const consultaTransportadoras = useQuery({ queryKey: ['integracoes', 'transportadoras', busca],
    queryFn: () => listarTransportadorasIntegracao(busca), enabled: rastreio && !credencial })
  const opcoes = new Map((consultaTransportadoras.data ?? []).map((item) => [item.id, item]))
  if (transportadora) opcoes.set(transportadora.id, transportadora)
  const [token, setToken] = useState('')
  const salvar = useMutation({
    gcTime: 0,
    mutationFn: async () => credencial
      ? { credencial: await editarCredencial(credencial.id, nome, escopos, credencial.transportadoraId ?? undefined), token: null }
      : criarCredencial(nome, escopos, transportadora?.id),
    onSuccess: (resultado) => {
      if (resultado.token) {
        setToken(resultado.token)
      } else {
        cache.setQueryData<CredencialIntegracao[]>(chaveCredenciais, (atuais) =>
          atuais?.map((atual) => atual.id === resultado.credencial.id ? resultado.credencial : atual))
        showToast('Credencial atualizada.', 'success')
        onClose()
      }
      void cache.invalidateQueries({ queryKey: chaveCredenciais })
    },
  })
  async function copiar() {
    try {
      await navigator.clipboard.writeText(token)
      showToast('Token copiado.', 'success')
    } catch {
      showToast('Selecione e copie o token no campo.', 'error')
    }
  }
  return <Modal open title={token ? 'Token de integração' : credencial ? 'Editar credencial de entrada' : 'Nova credencial de entrada'}
    onClose={() => { if (!salvar.isPending) onClose() }} footer={token
      ? <Button onClick={onClose}>Concluir</Button>
      : <>
        <Button variant="secondary" onClick={onClose} disabled={salvar.isPending}>Voltar</Button>
        <Button type="submit" form="integracao-credencial" disabled={!nome.trim() || !escopos.length || (rastreio && !credencial && !transportadora)}
          loading={salvar.isPending}>{credencial ? 'Salvar alterações' : 'Gerar token'}</Button>
      </>}>
    {token ? <div className="form">
      <p>Copie o token agora. Ele é exibido somente nesta tela.</p>
      <label className="field"><span className="field__label">Token Bearer</span>
        <input className="field__input integracao-token" readOnly value={token} onFocus={(e) => e.target.select()} />
      </label>
      <Button variant="secondary" iconLeft={<Copy size={16} aria-hidden="true" />} onClick={() => void copiar()}>Copiar token</Button>
    </div> : <form id="integracao-credencial" className="form" onSubmit={(e) => { e.preventDefault(); salvar.mutate() }}>
      <label className="field"><span className="field__label">Nome do sistema</span>
        <input className="field__input" required maxLength={100} value={nome} onChange={(e) => setNome(e.target.value)} />
      </label>
      {credencial?.transportadoraId ? <p>Rastreio da transportadora #{credencial.transportadoraId}</p> :
        <Selecao<EscopoIntegracao> title="Operações autorizadas" opcoes={ESCOPOS_INTEGRACAO} selecionados={escopos}
          onChange={(novos) => {
            setEscopos(novos.includes('RASTREIO') ? ['RASTREIO'] : novos)
            if (!novos.includes('RASTREIO')) setTransportadora(undefined)
          }} />}
      {rastreio && !credencial && <>
        <label className="field"><span className="field__label">Buscar transportadora</span>
          <input className="field__input" type="search" value={busca} onChange={(e) => setBusca(e.target.value)} />
        </label>
        <label className="field"><span className="field__label">Transportadora vinculada</span>
          <select required className="field__input" value={transportadora?.id ?? ''}
            onChange={(e) => setTransportadora(opcoes.get(Number(e.target.value)))}>
            <option value="">Selecione uma transportadora</option>
            {[...opcoes.values()].map((item) => <option key={item.id} value={item.id}>{item.nome}</option>)}
          </select>
        </label>
        {consultaTransportadoras.error && <p role="alert" className="state--error">{consultaTransportadoras.error.message}</p>}
      </>}
      {salvar.error && <p role="alert" className="state--error">{mensagem(salvar.error)}</p>}
    </form>}
  </Modal>
}

function CabecalhoPainel({ title, icon, action, children }: { title: string; icon: ReactNode; action: ReactNode; children: ReactNode }) {
  return <div className="integracao-painel__cabecalho">
    <div><h2 className="panel__title">{icon}{title}</h2><p>{children}</p></div>
    {action}
  </div>
}

export function ConfiguracoesIntegracaoPage() {
  const destinos = useQuery({ queryKey: chaveDestinos, queryFn: listarDestinos })
  const credenciais = useQuery({ queryKey: chaveCredenciais, queryFn: listarCredenciais })
  const cache = useQueryClient()
  const { showToast } = useToast()
  const [edicao, setEdicao] = useState<DestinoIntegracao | null | undefined>()
  const [exclusao, setExclusao] = useState<DestinoIntegracao | null>(null)
  const [credencialEmEdicao, setCredencialEmEdicao] = useState<CredencialIntegracao | null | undefined>()
  const [revogacao, setRevogacao] = useState<CredencialIntegracao | null>(null)
  const excluir = useMutation({
    mutationFn: excluirDestino,
    onSuccess: (_, id) => {
      cache.setQueryData<DestinoIntegracao[]>(chaveDestinos, (atuais) => atuais?.filter((destino) => destino.id !== id))
      void cache.invalidateQueries({ queryKey: chaveDestinos })
      showToast('Destino excluído.', 'success')
      setExclusao(null)
    },
  })
  const revogar = useMutation({
    mutationFn: revogarCredencial,
    onSuccess: () => {
      void cache.invalidateQueries({ queryKey: chaveCredenciais })
      showToast('Credencial revogada.', 'success')
      setRevogacao(null)
    },
    onError: (erro) => { showToast(mensagem(erro), 'error') },
  })

  return <section className="page">
    <PageHeader title="Configurações de integração" icon={Plug} highlight description="Conecte o PonteWMS ao ERP e a outros sistemas.">
      <div className="page__actions">
        <Link className="btn btn--secondary btn--sm" to={ROTA_DOCUMENTACAO_INTEGRACAO}>
          <BookOpen size={16} aria-hidden="true" /> Documentação da API
        </Link>
        <Link className="btn btn--secondary btn--sm" to={ROTA_INTEGRACOES + '/logs'}>Ver logs</Link>
      </div>
    </PageHeader>
    <section className="panel integracao-painel">
      <CabecalhoPainel title="Destinos de saída" icon={<ArrowUpRight size={19} aria-hidden="true" />}
        action={<Button iconLeft={<Plus size={16} aria-hidden="true" />} onClick={() => setEdicao(null)}>Novo destino</Button>}>
        Envie eventos do PonteWMS para APIs REST.
      </CabecalhoPainel>
      {destinos.isLoading && <Spinner label="Carregando destinos..." />}
      {destinos.error && <ErrorState message={mensagem(destinos.error)} onRetry={() => void destinos.refetch()} />}
      {destinos.data?.length === 0 && <EmptyState title="Nenhum destino cadastrado" />}
      {!!destinos.data?.length && <div className="integracao-lista">
        {destinos.data.map((destino) => <div className="integracao-linha" key={destino.id}>
          <div><strong>{destino.nome}</strong>
            <p><code>{destino.metodo}</code> {destino.url}</p>
            <small>{destino.eventos.length === 1 ? '1 evento' : destino.eventos.length + ' eventos'} · {destino.autenticacao === 'NENHUMA' ? 'Sem autenticação' : destino.autenticacao}</small>
          </div>
          <span className={destino.ativo ? 'badge badge--success' : 'badge badge--neutral'}>{destino.ativo ? 'Ativo' : 'Inativo'}</span>
          <div className="integracao-linha__acoes">
            <Button variant="secondary" size="sm" onClick={() => setEdicao(destino)} iconLeft={<Pencil size={15} aria-hidden="true" />}>Editar</Button>
            <Button variant="danger" size="sm" iconLeft={<Trash2 size={15} aria-hidden="true" />}
              aria-label={'Excluir destino ' + destino.nome} onClick={() => { excluir.reset(); setExclusao(destino) }}>Excluir</Button>
          </div>
        </div>)}
      </div>}
    </section>
    <section className="panel integracao-painel">
      <CabecalhoPainel title="Credenciais de entrada" icon={<KeyRound size={19} aria-hidden="true" />}
        action={<Button iconLeft={<Plus size={16} aria-hidden="true" />} onClick={() => setCredencialEmEdicao(null)}>Nova credencial</Button>}>
        Libere a API <code>{new URL(buildUrl('/integracao/v1')).pathname}</code> para cada sistema e escolha quais operações ele pode executar.
      </CabecalhoPainel>
      {credenciais.isLoading && <Spinner label="Carregando credenciais..." />}
      {credenciais.error && <ErrorState message={mensagem(credenciais.error)} onRetry={() => void credenciais.refetch()} />}
      {credenciais.data?.length === 0 && <EmptyState title="Nenhuma credencial cadastrada" />}
      {!!credenciais.data?.length && <div className="integracao-lista">
        {credenciais.data.map((credencial) => <div className="integracao-linha" key={credencial.id}>
          <div><strong>{credencial.nome}</strong>
            <p>{credencial.escopos.map((escopo) => ESCOPOS_INTEGRACAO[escopo]).join(' · ')}
              {credencial.transportadoraId && ' · Transportadora #' + credencial.transportadoraId}</p>
            <small>Criada em {formatoData.format(new Date(credencial.criadoEm))}</small>
          </div>
          <span className={credencial.revogadoEm ? 'badge badge--neutral' : 'badge badge--success'}>{credencial.revogadoEm ? 'Revogada' : 'Ativa'}</span>
          {!credencial.revogadoEm && <div className="integracao-linha__acoes">
            <Button variant="secondary" size="sm" onClick={() => setCredencialEmEdicao(credencial)}
              iconLeft={<Pencil size={15} aria-hidden="true" />} aria-label={'Editar credencial ' + credencial.nome}>Editar</Button>
            <Button variant="secondary" size="sm" onClick={() => setRevogacao(credencial)}
              iconLeft={<ShieldOff size={15} aria-hidden="true" />}>Revogar</Button>
          </div>}
        </div>)}
      </div>}
    </section>
    {edicao !== undefined && <DestinoDialog destino={edicao} onClose={() => setEdicao(undefined)} />}
    {exclusao && <Modal open title="Excluir destino de saída"
      onClose={() => { if (!excluir.isPending) setExclusao(null) }}
      footer={<>
        <Button variant="secondary" disabled={excluir.isPending} onClick={() => setExclusao(null)}>Cancelar</Button>
        <Button variant="danger" loading={excluir.isPending} onClick={() => excluir.mutate(exclusao.id)}>Excluir destino</Button>
      </>}>
      <p>Os envios pendentes para <strong>{exclusao.nome}</strong> serão cancelados. As tentativas registradas continuam nos logs.</p>
      {excluir.error && <p role="alert" className="state--error">{mensagem(excluir.error)}</p>}
    </Modal>}
    {credencialEmEdicao !== undefined && <CredencialDialog credencial={credencialEmEdicao}
      onClose={() => setCredencialEmEdicao(undefined)} />}
    {revogacao && <ConfirmDialog open title="Revogar credencial"
      message={'O sistema ' + revogacao.nome + ' perderá o acesso associado a este token.'}
      confirmLabel="Revogar" onConfirm={() => revogar.mutate(revogacao.id)}
      onCancel={() => { if (!revogar.isPending) setRevogacao(null) }} />}
  </section>
}

function formatarPayload(conteudo: string | null) {
  if (!conteudo) return 'Sem conteúdo.'
  try { return JSON.stringify(JSON.parse(conteudo), null, 2) }
  catch { return conteudo }
}

function DetalheLog({ id, onClose }: { id: number; onClose: () => void }) {
  const consulta = useQuery({ queryKey: ['integracoes', 'log', id], queryFn: () => buscarLog(id) })
  const log = consulta.data
  return <Modal open size="wide" title={'Registro de integração #' + id} onClose={onClose} footer={<Button onClick={onClose}>Fechar</Button>}>
    {consulta.isLoading && <Spinner label="Carregando detalhes..." />}
    {consulta.error && <ErrorState message={mensagem(consulta.error)} onRetry={() => void consulta.refetch()} />}
    {log && <div className="form">
      <div className="integracao-log-meta"><strong>{log.integracao}</strong><span>{log.metodo} {log.endpoint}</span>
        <span>{log.status ? 'HTTP ' + log.status : 'Sem resposta HTTP'} · {log.duracaoMs} ms{log.tentativa ? ' · Tentativa ' + log.tentativa : ''}</span>
      </div>
      <div className="integracao-form-grid">
        <section className="integracao-payload"><h3>{log.direcao === 'ENTRADA' ? 'Payload recebido' : 'Payload enviado'}</h3>
          <pre>{formatarPayload(log.payload)}</pre></section>
        <section className="integracao-payload"><h3>{log.direcao === 'ENTRADA' ? 'Resposta do PonteWMS' : 'Resposta do destino'}</h3>
          <pre>{formatarPayload(log.resposta)}</pre></section>
      </div>
    </div>}
  </Modal>
}

export function LogsIntegracaoPage() {
  const { usuario } = useAuth()
  const [pagina, setPagina] = useState(0)
  const [direcao, setDirecao] = useState<DirecaoIntegracao | undefined>()
  const [log, setLog] = useState<number>()
  const consulta = useQuery({ queryKey: ['integracoes', 'logs', pagina, direcao], queryFn: () => listarLogs(pagina, direcao) })
  return <section className="page">
    <PageHeader title="Logs de integração" icon={ClipboardList} highlight description="Acompanhe as requisições, os envios e suas respostas.">
      {usuario?.perfil === 'SUPERVISOR' && <Link className="btn btn--secondary btn--sm" to={ROTA_INTEGRACOES}>Configurar integrações</Link>}
    </PageHeader>
    <section className="panel integracao-filtros">
      <label className="field"><span className="field__label">Direção</span>
        <select className="field__input" value={direcao ?? ''} onChange={(e) => {
          setDirecao(e.target.value ? e.target.value as DirecaoIntegracao : undefined)
          setPagina(0)
        }}><option value="">Todas</option><option value="ENTRADA">Entrada</option><option value="SAIDA">Saída</option></select>
      </label>
      <Button variant="secondary" onClick={() => void consulta.refetch()} loading={consulta.isFetching}>Atualizar</Button>
    </section>
    {consulta.isLoading && <Spinner label="Carregando logs..." />}
    {consulta.error && <ErrorState message={mensagem(consulta.error)} onRetry={() => void consulta.refetch()} />}
    {consulta.data?.length === 0 && <EmptyState title="Nenhuma comunicação registrada nesta página" />}
    {!!consulta.data?.length && <TablePanel title="Comunicações" count={consulta.data.length}>
      <table className="table">
        <thead><tr><th>Data e hora</th><th>Direção</th><th>Integração</th><th>Evento</th><th>Resposta</th><th>Ações</th></tr></thead>
        <tbody>{consulta.data.map((linha) => <tr key={linha.id}>
          <td>{formatoData.format(new Date(linha.criadoEm))}</td>
          <td><span className="integracao-direcao">
            {linha.direcao === 'ENTRADA' ? <><ArrowDownLeft size={15} aria-hidden="true" /> Entrada</> : <><ArrowUpRight size={15} aria-hidden="true" /> Saída</>}
          </span></td>
          <td><strong>{linha.integracao}</strong></td>
          <td>{EVENTOS_INTEGRACAO[linha.evento as EventoIntegracao] ?? linha.evento.replace(/_/g, ' ')}</td>
          <td><span className={linha.status >= 200 && linha.status < 300 ? 'badge badge--success' : 'badge badge--warning'}>
            {linha.status || 'Sem resposta'}
          </span></td>
          <td><Button variant="secondary" size="sm" onClick={() => setLog(linha.id)}>Ver detalhes</Button></td>
        </tr>)}</tbody>
      </table>
    </TablePanel>}
    <div className="page__actions">
      <Button size="sm" variant="secondary" disabled={pagina === 0 || consulta.isFetching} onClick={() => setPagina(pagina - 1)}>Anterior</Button>
      <span className="integracao-pagina">Página {pagina + 1}</span>
      <Button size="sm" variant="secondary" disabled={consulta.data?.length !== 50 || consulta.isFetching} onClick={() => setPagina(pagina + 1)}>Próxima</Button>
    </div>
    {log !== undefined && <DetalheLog id={log} onClose={() => setLog(undefined)} />}
  </section>
}
