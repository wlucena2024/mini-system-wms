import { useRef, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Truck } from 'lucide-react'
import { useSearchParams } from 'react-router-dom'
import { del, get, post, postIdempotente, put } from '../api/client'
import { useAuth } from '../auth/AuthContext'
import { CarregamentoCarga, type Carregamento } from '../components/CarregamentoCarga'
import { ComprovantesCarga, type Comprovante } from '../components/ComprovantesCarga'
import { SelecionarEntidade } from '../components/SelecionarEntidade'
import { Button } from '../components/Button'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { PendenciasTransporte } from '../components/PendenciasTransporte'
import { StatusBadge } from '../components/StatusBadge'
import { TablePanel } from '../components/TablePanel'
import { formatarDataIso } from '../utils/semana'

type Evento = 'COLETA' | 'ENTREGA' | 'OCORRENCIA'
interface Carga {
  id: number; transportadora: string; rastreio: string | null; estado: 'PREPARADA' | 'COLETADA' | 'ENTREGUE'
  expedicoes: number; volumes: number; criadoEm: string
}
interface Prazos { coletaPrevista: string | null; entregaPrevista: string | null }
interface Expedicao { id: number; pedidoId: number; pedido: string; transportadora: string | null; volumes: number; expedidoEm: string | null }
interface Detalhe {
  carga: Carga & Prazos
  expedicoes: Expedicao[]
  eventos: { evento: Evento; observacao: string | null; registradoEm: string; registradoPor: string;
    ocorridoEm: string | null; eventoExternoId: string | null }[]
  carregamento: Carregamento
  comprovantes: Comprovante[]
}
const estados = { PREPARADA: 'Preparada', COLETADA: 'Coletada', ENTREGUE: 'Entregue' }
const eventos = { COLETA: 'Coleta', ENTREGA: 'Entrega', OCORRENCIA: 'Ocorrência' }
const BASE = '/cargas'

function rotuloExpedicao(expedicao: Expedicao) {
  const data = expedicao.expedidoEm ? formatarDataIso(expedicao.expedidoEm.slice(0, 10)) : 'Sem data de confirmação'
  return `${expedicao.pedido} · ${expedicao.volumes} ${expedicao.volumes === 1 ? 'volume' : 'volumes'} · ${data}`
}

export function CargasPage({ coletor = false }: { coletor?: boolean }) {
  const cache = useQueryClient()
  const { usuario } = useAuth()
  const [params, setParams] = useSearchParams()
  const pedido = Number(params.get('pedido'))
  const cargaParam = Number(params.get('carga'))
  const [transportadora, setTransportadora] = useState('')
  const [transportadoraId, setTransportadoraId] = useState<number>()
  const [mostrarSemData, setMostrarSemData] = useState(false)
  const [pagina, setPagina] = useState(0)
  const [selecionada, setSelecionada] = useState<number | null>(null)
  const formCarga = useRef<HTMLFormElement>(null)
  const porPedido = useQuery({ queryKey: ['cargas', 'pedido', pedido], enabled: Number.isSafeInteger(pedido) && pedido > 0,
    queryFn: () => get<{ cargaId: number | null }>(BASE + '/pedidos/' + pedido) })
  const detalheId = selecionada ?? (Number.isSafeInteger(cargaParam) && cargaParam > 0 ? cargaParam : null)
    ?? porPedido.data?.cargaId ?? null
  const detalheKey = ['cargas', 'detalhe', detalheId] as const
  const lista = useQuery({ queryKey: ['cargas', pagina], queryFn: () => get<Carga[]>(BASE, { pagina }) })
  const disponiveis = useQuery({ queryKey: ['cargas', 'expedicoes'], enabled: !coletor, queryFn: () => get<Expedicao[]>(BASE + '/expedicoes') })
  const detalhe = useQuery({ queryKey: detalheKey, enabled: detalheId !== null, refetchInterval: 30_000,
    queryFn: () => get<Detalhe>(BASE + '/' + detalheId) })
  const criar = useMutation({
    mutationFn: (corpo: { transportadora: string; transportadoraId?: number; rastreio: string; expedicoes: number[] } & Prazos) => postIdempotente<number>(BASE, corpo),
    onSuccess: (id) => { setPagina(0); setSelecionada(id); void cache.invalidateQueries({ queryKey: ['cargas'] }) },
  })
  const registrar = useMutation({
    mutationFn: ({ id, evento, observacao }: { id: number; evento: Evento; observacao?: string }) =>
      postIdempotente<string>(BASE + '/' + id + '/eventos', { evento, observacao }),
    onSuccess: atualizarTransporte,
  })
  const alterar = useMutation({
    mutationFn: ({ id, expedicao, remover }: { id: number; expedicao: number; remover: boolean }) => {
      const rota = BASE + '/' + id + '/expedicoes/' + expedicao
      return remover ? del<void>(rota) : post<void>(rota)
    },
    onSuccess: () => cache.invalidateQueries({ queryKey: ['cargas'] }),
  })
  const rastrear = useMutation({
    mutationFn: ({ id, codigo }: { id: number; codigo: string }) => put<Detalhe>(BASE + '/' + id + '/rastreio', { codigo }),
    onSuccess: () => cache.invalidateQueries({ queryKey: ['cargas'] }),
  })
  const salvarPrazos = useMutation({
    mutationFn: ({ id, ...prazos }: { id: number } & Prazos) => put<Detalhe>(BASE + '/' + id + '/prazos', prazos),
    onSuccess: atualizarTransporte,
  })

  function atualizarTransporte() {
    void cache.invalidateQueries({ queryKey: ['alertas'] })
    return cache.invalidateQueries({ queryKey: ['cargas'] })
  }

  function prepararExpedicao(id: number) {
    const campo = formCarga.current?.querySelector<HTMLInputElement>(`input[name="expedicao"][value="${id}"]`)
    if (campo) {
      campo.checked = true
      campo.focus()
    } else {
      formCarga.current?.scrollIntoView({ block: 'start' })
      void cache.invalidateQueries({ queryKey: ['cargas'] })
    }
  }

  function fechar() {
    setSelecionada(null)
    if (params.has('pedido') || params.has('carga')) setParams({}, { replace: true })
    registrar.reset()
    alterar.reset()
    rastrear.reset()
    salvarPrazos.reset()
  }

  const atual = detalhe.data?.carga
  const carregamento = detalhe.data?.carregamento
  const aguardandoVolume = carregamento?.conferenciaObrigatoria && carregamento.volumes.length > 0 && !carregamento.concluidoEm
  const podeEditarCarga = !coletor && atual?.estado === 'PREPARADA' && !carregamento?.concluidoEm
  const erro = lista.error ?? disponiveis.error ?? porPedido.error ?? criar.error
  const semData = disponiveis.data?.filter((expedicao) => !expedicao.expedidoEm).length ?? 0
  const expedicoesParaCarga = disponiveis.data?.filter((expedicao) => mostrarSemData || expedicao.expedidoEm) ?? []
  const controleSemData = semData > 0 && <label>
    <input type="checkbox" checked={mostrarSemData} onChange={(e) => setMostrarSemData(e.target.checked)} />{' '}
    Mostrar registros sem data de confirmação ({semData})
  </label>

  return (
    <section className="page">
      <PageHeader title={coletor ? 'Carregamento' : 'Cargas e entregas'} icon={Truck} />
      {erro && <p role="alert" className="field-error">{erro.message}</p>}
      {porPedido.data?.cargaId === null && <p role="status">Este pedido ainda está sem carga vinculada.</p>}
      {!coletor && <PendenciasTransporte abrirCarga={setSelecionada} prepararExpedicao={prepararExpedicao} />}
      {!coletor && <form className="panel" ref={formCarga} onSubmit={(e) => {
        e.preventDefault()
        const form = e.currentTarget
        const dados = new FormData(form)
        const expedicoes = dados.getAll('expedicao').map(Number)
        if (expedicoes.length) criar.mutate({ transportadora: transportadora.trim(), transportadoraId,
          rastreio: String(dados.get('rastreio')).trim(), expedicoes, ...lerPrazos(dados) },
          { onSuccess: () => { form.reset(); setTransportadora(''); setTransportadoraId(undefined) } })
      }}>
        <h2 className="panel__title">Preparar carga</h2>
        <div className="filters filtros-carga">
          <SelecionarEntidade papel="TRANSPORTADORA" selecionada={transportadoraId} nome={transportadora}
            manual={{ name: 'transportadora', required: true, maxLength: 120,
              onChange: (e) => { setTransportadora(e.target.value); setTransportadoraId(undefined) } }}
            onChange={(e) => { setTransportadoraId(e?.id); if (e) setTransportadora(e.nome) }} />
          <label className="field"><span className="field__label">Código de rastreio</span>
            <input className="field__input" name="rastreio" maxLength={120} />
            <small className="field__hint">Deixe em branco para aplicar a estratégia de rastreio da unidade.</small>
          </label>
          <CamposPrazos />
        </div>
        <fieldset className="form">
          <legend>Expedições aguardando carga</legend>
          <p className="field__hint">Aqui aparecem as expedições concluídas que ainda estão sem carga. A coleta pela transportadora é registrada no detalhe da carga.</p>
          {disponiveis.isPending && <p role="status">Carregando expedições…</p>}
          {disponiveis.isSuccess && expedicoesParaCarga.length === 0 && <p>Nenhuma expedição nesta seleção.</p>}
          {expedicoesParaCarga.map((x) => <label key={x.id}>
            <input type="checkbox" name="expedicao" value={x.id} /> {rotuloExpedicao(x)}
            {x.transportadora && ' · ' + x.transportadora}
          </label>)}
          {controleSemData}
        </fieldset>
        <Button type="submit" disabled={!expedicoesParaCarga.length} loading={criar.isPending}>Criar carga</Button>
      </form>}
      <TablePanel title="Cargas registradas" count={lista.data?.length ?? 0}>
        <table className="table table--cards" role="table"><thead><tr><th>Carga</th><th>Transportadora</th><th>Rastreio</th>
          <th>Expedições</th><th>Volumes</th><th>Situação</th><th>Ações</th></tr></thead>
          <tbody>{lista.data?.map((c) => <tr key={c.id}>
            <td data-label="Carga"><span className="table__identifier">#{c.id}</span></td>
            <td className="table__identity" data-label="Transportadora">{c.transportadora}</td>
            <td data-label="Rastreio">{c.rastreio || '—'}</td>
            <td className="table__num" data-label="Expedições">{c.expedicoes}</td>
            <td className="table__num" data-label="Volumes">{c.volumes}</td>
            <td data-label="Situação"><StatusBadge status={c.estado} /></td>
            <td className="table__actions"><Button variant="secondary" size="sm" className="table__action--main" onClick={() => setSelecionada(c.id)}>Abrir</Button></td>
          </tr>)}</tbody>
        </table>
      </TablePanel>
      <div className="filters__actions">
        <Button variant="secondary" disabled={pagina === 0} onClick={() => setPagina(pagina - 1)}>Anterior</Button>
        <Button variant="secondary" disabled={lista.data?.length !== 50} onClick={() => setPagina(pagina + 1)}>Próxima</Button>
      </div>
      <Modal open={detalheId !== null} title={'Carga #' + (detalheId ?? '')} onClose={fechar} size="wide">
        {detalhe.isLoading && <p role="status">Carregando carga...</p>}
        {(detalhe.error || registrar.error || alterar.error || rastrear.error || salvarPrazos.error) && <p role="alert">
          {(detalhe.error ?? registrar.error ?? alterar.error ?? rastrear.error ?? salvarPrazos.error)?.message}
        </p>}
        {atual && detalhe.data && carregamento && <>
          <p>{atual.transportadora} · {estados[atual.estado]}{atual.rastreio && ' · ' + atual.rastreio}</p>
          {!coletor && atual.estado !== 'ENTREGUE' && (
            <form className="filters" key={`prazos-${atual.id}-${atual.coletaPrevista}-${atual.entregaPrevista}`}
              onSubmit={(e) => {
                e.preventDefault()
                salvarPrazos.mutate({ id: atual.id, ...lerPrazos(new FormData(e.currentTarget)) })
              }}>
              <CamposPrazos prazos={atual} coletaEncerrada={atual.estado !== 'PREPARADA'} />
              <Button type="submit" variant="secondary" loading={salvarPrazos.isPending}>Salvar prazos</Button>
            </form>
          )}
          {!coletor && usuario?.perfil === 'SUPERVISOR' && !detalhe.data.eventos.some((e) => e.eventoExternoId) &&
            <form className="filters" key={atual.id} onSubmit={(e) => {
              e.preventDefault()
              const codigo = String(new FormData(e.currentTarget).get('codigo')).trim()
              if (codigo) rastrear.mutate({ id: atual.id, codigo })
            }}>
              <label className="field"><span className="field__label">Código de rastreio</span>
                <input className="field__input" name="codigo" defaultValue={atual.rastreio ?? ''} maxLength={120} required />
              </label>
              <Button type="submit" variant="secondary" loading={rastrear.isPending}>Salvar rastreio</Button>
            </form>}
          <h3>Expedições e volumes</h3>
          <ul>{detalhe.data?.expedicoes.map((x) => <li key={x.id}>
            {x.pedido} · {x.volumes} volume(s)
            {podeEditarCarga && <Button size="sm" variant="ghost" disabled={alterar.isPending}
              onClick={() => alterar.mutate({ id: atual.id, expedicao: x.id, remover: true })}>Remover da carga</Button>}
          </li>)}</ul>
          {podeEditarCarga && <form className="filters" onSubmit={(e) => {
            e.preventDefault()
            const expediente = Number(new FormData(e.currentTarget).get('documento'))
            if (expediente) alterar.mutate({ id: atual.id, expedicao: expediente, remover: false })
          }}>
            <label className="field"><span className="field__label">Incluir expedição</span>
              <select className="field__input" name="documento" required>
                <option value="">Selecione</option>
                {expedicoesParaCarga.map((x) => <option key={x.id} value={x.id}>{rotuloExpedicao(x)}</option>)}
              </select>
            </label>
            {controleSemData}
            <Button type="submit" size="sm" variant="secondary" disabled={alterar.isPending || !expedicoesParaCarga.length}>Incluir</Button>
          </form>}
          <CarregamentoCarga key={atual.id} carga={atual} expedicoes={detalhe.data.expedicoes} dados={carregamento}
            coletor={coletor} atualizar={(dados) => cache.setQueryData<Detalhe>(detalheKey, (anterior) =>
              anterior && ({ ...anterior, carregamento: dados }))} />
          <h3>Histórico de transporte</h3>
          <ul>{detalhe.data?.eventos.map((e, indice) => <li key={indice}>
            {eventos[e.evento]} · {new Date(e.ocorridoEm ?? e.registradoEm).toLocaleString('pt-BR')} · {e.eventoExternoId ? 'Transportadora' : e.registradoPor}
            {e.observacao && <span className="cell-sub">{e.observacao}</span>}
          </li>)}</ul>
          {!coletor && atual.estado === 'ENTREGUE' && <ComprovantesCarga cargaId={atual.id} pedidos={detalhe.data.expedicoes}
            comprovantes={detalhe.data.comprovantes ?? []} atualizar={() => void cache.invalidateQueries({ queryKey: detalheKey })} />}
          {!coletor && atual.estado === 'PREPARADA' && aguardandoVolume && <p>Conclua o carregamento no coletor para liberar a coleta.</p>}
          {!coletor && atual.estado !== 'ENTREGUE' && <Button disabled={registrar.isPending || atual.expedicoes === 0
            || (atual.estado === 'PREPARADA' && aguardandoVolume)}
            onClick={() => registrar.mutate({ id: atual.id, evento: atual.estado === 'PREPARADA' ? 'COLETA' : 'ENTREGA' })}>
            {atual.estado === 'PREPARADA' ? 'Confirmar coleta' : 'Confirmar entrega'}
          </Button>}
          {!coletor && <form className="filters" onSubmit={(e) => {
            e.preventDefault()
            const form = e.currentTarget
            const observacao = String(new FormData(form).get('observacao')).trim()
            if (observacao) registrar.mutate({ id: atual.id, evento: 'OCORRENCIA', observacao }, { onSuccess: () => form.reset() })
          }}>
            <label className="field"><span className="field__label">Ocorrência</span>
              <input className="field__input" name="observacao" required maxLength={255} />
            </label>
            <Button type="submit" variant="secondary" disabled={registrar.isPending}>Registrar ocorrência</Button>
          </form>}
        </>}
      </Modal>
    </section>
  )
}

function CamposPrazos({ prazos, coletaEncerrada = false }: { prazos?: Prazos; coletaEncerrada?: boolean }) {
  return <>
    <label className="field"><span className="field__label">Coleta prevista</span>
      <input type="date" name="coletaPrevista" className="field__input"
        defaultValue={prazos?.coletaPrevista ?? ''} disabled={coletaEncerrada} />
    </label>
    <label className="field"><span className="field__label">Entrega prevista</span>
      <input type="date" name="entregaPrevista" className="field__input" defaultValue={prazos?.entregaPrevista ?? ''} />
    </label>
  </>
}

function lerPrazos(dados: FormData): Prazos {
  return {
    coletaPrevista: String(dados.get('coletaPrevista') ?? '') || null,
    entregaPrevista: String(dados.get('entregaPrevista') ?? '') || null,
  }
}
