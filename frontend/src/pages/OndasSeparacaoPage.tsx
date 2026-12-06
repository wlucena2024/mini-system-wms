import { useRef, useState, type FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Layers, Plus } from 'lucide-react'
import {
  concluirPedidoOnda, consultarOnda, criarOnda, criteriosOnda, encerrarOnda, lerNaOnda, listarOndas, listarPedidosElegiveis,
  ondasKey, type CriterioOnda, type DetalheOnda, type PassoOnda, type PedidoOnda,
} from '../api/ondasSeparacao'
import { useAuth } from '../auth/AuthContext'
import { ROTA_COLETOR_ONDAS, ROTAS_COLETORES_SAIDA } from '../auth/permissoesTelas'
import { Button } from '../components/Button'
import { ConfirmDialog } from '../components/ConfirmDialog'
import { ErrorState } from '../components/ErrorState'
import { EtiquetaImprimivel } from '../components/EtiquetaVolume'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { PaginacaoLista } from '../components/PaginacaoLista'
import { TablePanel } from '../components/TablePanel'
import { invalidarAcompanhamentoSaida } from '../hooks/useExpedicoes'
import { useToast } from '../hooks/useToast'
import { normalizarEtiqueta } from '../utils/etiqueta'

const situacaoOnda = { ABERTA: 'Aberta', ENCERRADA: 'Encerrada', CANCELADA: 'Cancelada' }
const situacaoPedido = {
  PENDENTE: 'Faltam leituras', PRONTO: 'Pronto para concluir', DIVERGENCIA: 'Em divergência',
  SEPARADO: 'Separado', LIBERADO: 'Liberado da onda', INDISPONIVEL: 'Fora da separação',
}

export function OndasSeparacaoPage({ coletor = false }: { coletor?: boolean }) {
  const { usuario } = useAuth()
  const cache = useQueryClient()
  const { showToast } = useToast()
  const supervisor = !coletor && usuario?.perfil === 'SUPERVISOR'
  const [params, setParams] = useSearchParams()
  const id = Number(params.get('onda'))
  const aberta = Number.isSafeInteger(id) && id > 0
  const [pagina, setPagina] = useState(0)
  const [criando, setCriando] = useState(false)
  const [cancelando, setCancelando] = useState(false)
  const lista = useQuery({ queryKey: [...ondasKey, 'lista', pagina], queryFn: () => listarOndas(pagina), enabled: !aberta })
  const chave = [...ondasKey, 'detalhe', id] as const
  const detalhe = useQuery({ queryKey: chave, queryFn: () => consultarOnda(id), enabled: aberta })
  const encerrar = useMutation({
    mutationFn: (cancelar: boolean) => encerrarOnda(id, cancelar),
    onSuccess: (onda) => {
      setCancelando(false)
      void cache.invalidateQueries({ queryKey: ondasKey })
      showToast(onda.situacao === 'CANCELADA' ? 'Onda cancelada.' : 'Onda encerrada.', 'success')
    },
  })

  return <section className="page">
    <PageHeader title={aberta ? 'Onda #' + id : 'Ondas de separação'} icon={Layers}>
      {aberta && <Button variant="secondary" onClick={() => setParams({})}>Voltar às ondas</Button>}
      {aberta && !coletor && detalhe.data?.onda.situacao === 'ABERTA' &&
        <Link className="btn btn--secondary" to={ROTA_COLETOR_ONDAS + '?onda=' + id}>Abrir coletor</Link>}
      {!aberta && supervisor && <Button iconLeft={<Plus size={16} />} onClick={() => setCriando(true)}>Nova onda</Button>}
    </PageHeader>
    {!aberta && <>
      <TablePanel title="Ondas" count={lista.data?.length ?? 0}>
        {lista.isLoading && <p role="status">Carregando ondas…</p>}
        {lista.error && <ErrorState message={lista.error.message} onRetry={() => lista.refetch()} />}
        {lista.data?.length === 0 && <p>Nenhuma onda nesta página.</p>}
        {Boolean(lista.data?.length) && <table className="table">
          <thead><tr><th>Onda</th><th>Critério</th><th>Pedidos</th><th>Situação</th></tr></thead>
          <tbody>{lista.data?.map((onda) => <tr key={onda.id}>
            <td><Link to={'?onda=' + onda.id}>#{onda.id} · {onda.referencia}</Link></td>
            <td>{criteriosOnda[onda.criterio]}</td><td>{onda.pedidos}</td><td>{situacaoOnda[onda.situacao]}</td>
          </tr>)}</tbody>
        </table>}
      </TablePanel>
      <PaginacaoLista pagina={pagina} temMais={lista.data?.length === 50} carregando={lista.isFetching} mudar={setPagina} />
    </>}
    {detalhe.isLoading && <p role="status">Carregando roteiro de separação…</p>}
    {detalhe.error && <ErrorState message={detalhe.error.message} onRetry={() => detalhe.refetch()} />}
    {detalhe.data && <>
      <section className="panel">
        <p><strong>{criteriosOnda[detalhe.data.onda.criterio]}</strong> · {detalhe.data.onda.referencia} · {situacaoOnda[detalhe.data.onda.situacao]}</p>
        {supervisor && detalhe.data.onda.situacao === 'ABERTA' && <div className="filters__actions">
          <Button variant="secondary" disabled={encerrar.isPending} onClick={() => { encerrar.reset(); setCancelando(true) }}>Cancelar onda</Button>
          <Button disabled={encerrar.isPending || detalhe.data.pedidos.some((p) => ['PENDENTE', 'PRONTO', 'DIVERGENCIA'].includes(p.situacao))}
            onClick={() => encerrar.mutate(false)}>Encerrar onda</Button>
        </div>}
        {encerrar.error && <p className="field-error" role="alert">{encerrar.error.message}</p>}
      </section>
      <Roteiro key={id} detalhe={detalhe.data} coletor={coletor} onAtualizar={(pedido) => {
        cache.setQueryData<DetalheOnda>(chave, (anterior) => anterior &&
          ({ ...anterior, pedidos: anterior.pedidos.map((p) => p.id === pedido.id ? pedido : p) }))
        invalidarAcompanhamentoSaida(cache)
      }} />
    </>}
    {criando && <NovaOnda onClose={() => setCriando(false)} onSuccess={(onda) => {
      setCriando(false)
      void cache.invalidateQueries({ queryKey: ondasKey })
      setParams({ onda: String(onda.onda.id) })
    }} />}
    <ConfirmDialog open={cancelando && aberta} title="Cancelar onda" confirmLabel="Cancelar onda" cancelLabel="Voltar"
      message={encerrar.error?.message ?? 'Os pedidos serão liberados da onda. As leituras já registradas continuarão no pedido.'}
      onConfirm={() => { if (!encerrar.isPending) encerrar.mutate(true) }} onCancel={() => { if (!encerrar.isPending) setCancelando(false) }} />
  </section>
}

function NovaOnda({ onClose, onSuccess }: { onClose: () => void; onSuccess: (onda: DetalheOnda) => void }) {
  const [criterio, setCriterio] = useState<CriterioOnda>('ROTA')
  const [referencia, setReferencia] = useState('')
  const [busca, setBusca] = useState('')
  const [pedidos, setPedidos] = useState<number[]>([])
  const elegiveis = useQuery({ queryKey: [...ondasKey, 'elegiveis'], queryFn: listarPedidosElegiveis })
  const gravar = useMutation({ mutationFn: () => criarOnda(criterio, referencia.trim(), pedidos), onSuccess })
  const exibidos = elegiveis.data?.filter((p) => (p.numero + ' ' + (p.cliente ?? '')).toLowerCase().includes(busca.toLowerCase()))

  return <Modal open title="Nova onda de separação" size="wide" onClose={() => { if (!gravar.isPending) onClose() }}
    footer={<Button type="submit" form="nova-onda-form" loading={gravar.isPending}
      disabled={pedidos.length < 2 || !referencia.trim()}>Criar onda</Button>}>
    <form id="nova-onda-form" onSubmit={(evento) => { evento.preventDefault(); gravar.mutate() }}>
      <div className="filters">
        <label className="field"><span className="field__label">Agrupar por</span>
          <select className="field__input" value={criterio} onChange={(e) => { setCriterio(e.target.value as CriterioOnda); setReferencia('') }}>
            {Object.entries(criteriosOnda).map(([valor, label]) => <option key={valor} value={valor}>{label}</option>)}
          </select>
        </label>
        <label className="field"><span className="field__label">{criteriosOnda[criterio]}</span>
          <input className="field__input" type={criterio === 'HORARIO_CORTE' ? 'time' : 'text'} maxLength={100} required
            value={referencia} onChange={(e) => setReferencia(e.target.value)} />
        </label>
      </div>
      <fieldset className="panel">
        <legend>Selecione de 2 a 40 pedidos · {pedidos.length} selecionados</legend>
        <label className="field"><span className="field__label">Buscar pedido ou cliente</span>
          <input className="field__input" type="search" value={busca} onChange={(e) => setBusca(e.target.value)} />
        </label>
        {elegiveis.isLoading && <p role="status">Carregando pedidos…</p>}
        {elegiveis.error && <ErrorState message={elegiveis.error.message} onRetry={() => elegiveis.refetch()} />}
        {exibidos?.length === 0 && <p>Nenhum pedido disponível.</p>}
        {exibidos?.map((pedido) => <label className="field" key={pedido.id}>
          <span><input type="checkbox" checked={pedidos.includes(pedido.id)} disabled={!pedidos.includes(pedido.id) && pedidos.length >= 40}
            onChange={(evento) => setPedidos((atuais) => evento.target.checked ? [...atuais, pedido.id] : atuais.filter((id) => id !== pedido.id))} />
            {' '}{pedido.numero}{pedido.cliente && ' · ' + pedido.cliente}</span>
        </label>)}
      </fieldset>
      {gravar.error && <p role="alert" className="field-error">{gravar.error.message}</p>}
    </form>
  </Modal>
}

function Roteiro({ detalhe, coletor, onAtualizar }: {
  detalhe: DetalheOnda; coletor: boolean; onAtualizar: (pedido: PedidoOnda) => void
}) {
  const [selecionado, setSelecionado] = useState<{ pedido: PedidoOnda; passo: PassoOnda }>()
  const [codigo, setCodigo] = useState('')
  const [caixaCodigo, setCaixaCodigo] = useState('')
  const [etiqueta, setEtiqueta] = useState<PedidoOnda>()
  const produtoInput = useRef<HTMLInputElement>(null)
  const caixaInput = useRef<HTMLInputElement>(null)
  const passos = detalhe.pedidos.flatMap((pedido) => pedido.passos.map((passo) => ({ pedido, passo })))
    .sort((a, b) => (a.passo.endereco === null ? 1 : 0) - (b.passo.endereco === null ? 1 : 0)
      || (a.passo.endereco ?? '').localeCompare(b.passo.endereco ?? '', 'pt-BR', { numeric: true })
      || a.passo.sku.localeCompare(b.passo.sku) || a.pedido.id - b.pedido.id)
  const gravar = useMutation({
    networkMode: 'always',
    mutationFn: ({ pedido, passo }: NonNullable<typeof selecionado>) => lerNaOnda(detalhe.onda.id, pedido, passo,
      codigo.trim(), caixaCodigo ? normalizarEtiqueta(caixaCodigo) : undefined),
    onSuccess: (atualizado) => {
      onAtualizar(atualizado)
      setCodigo('')
      setCaixaCodigo('')
      const anterior = selecionado?.passo
      const atual = atualizado.passos.find((passo) => passo.produtoId === anterior?.produtoId
        && passo.enderecoId === anterior.enderecoId && passo.saldoLoteId === anterior.saldoLoteId)
      setSelecionado(atual ? { pedido: atualizado, passo: atual } : undefined)
      if (atual) produtoInput.current?.focus()
    },
  })
  const concluir = useMutation({ mutationFn: (pedido: number) => concluirPedidoOnda(detalhe.onda.id, pedido), onSuccess: onAtualizar })

  function enviar(evento: FormEvent) {
    evento.preventDefault()
    if (selecionado) gravar.mutate(selecionado)
  }

  return <>
    <TablePanel title="Roteiro por posição" count={passos.length}>
      {passos.length === 0 ? <p>Nenhuma retirada pendente no roteiro.</p> : <table className="table">
        <thead><tr><th>Posição</th><th>Produto</th><th>Lote</th><th>Pedido</th><th>Restante</th>{coletor && <th>Ação</th>}</tr></thead>
        <tbody>{passos.map(({ pedido, passo }) => <tr key={[pedido.id, passo.produtoId, passo.enderecoId, passo.saldoLoteId].join('-')}>
          <td>{passo.endereco ?? 'Sem endereço'}</td><td>{passo.sku}<span className="cell-sub">{passo.produto}</span></td>
          <td>{passo.lote ?? '—'}{passo.bloqueado && <span className="field-error cell-sub">Bloqueado</span>}</td>
          <td>{pedido.numero}</td><td>{passo.restante}</td>
          {coletor && <td><Button size="sm" disabled={passo.bloqueado} onClick={() => {
            setSelecionado({ pedido, passo }); setCodigo(''); setCaixaCodigo(''); gravar.reset()
          }}>Ler produto</Button></td>}
        </tr>)}</tbody>
      </table>}
    </TablePanel>
    <TablePanel title="Pedidos da onda" count={detalhe.pedidos.length}>
      <table className="table">
        <thead><tr><th>Pedido</th><th>Caixa</th><th>Situação</th>{coletor && <th>Ação</th>}</tr></thead>
        <tbody>{detalhe.pedidos.map((pedido) => <tr key={pedido.id}>
          <td>{pedido.numero}</td><td>{pedido.caixaCodigo ? <>
            {pedido.caixaCodigo}{!coletor && <Button size="sm" variant="ghost" onClick={() => setEtiqueta(pedido)}>Etiqueta</Button>}
          </> : '—'}</td><td>{situacaoPedido[pedido.situacao]}{pedido.motivo && <span className="cell-sub">{pedido.motivo}</span>}</td>
          {coletor && <td>{pedido.situacao === 'PRONTO' && <Button size="sm" disabled={concluir.isPending}
            onClick={() => concluir.mutate(pedido.id)}>Concluir pedido</Button>}
            {pedido.situacao === 'DIVERGENCIA' && <Link to={ROTAS_COLETORES_SAIDA.separacao + '?documento=' + pedido.id}>Abrir divergência</Link>}
          </td>}
        </tr>)}</tbody>
      </table>
      {concluir.error && <p role="alert" className="field-error">{concluir.error.message}</p>}
    </TablePanel>
    {etiqueta?.caixaCodigo && <EtiquetaImprimivel titulo="Etiqueta de caixa de separação"
      descricao={'Pedido ' + etiqueta.numero} detalhe={'Onda #' + detalhe.onda.id}
      codigo={etiqueta.caixaCodigo} onClose={() => setEtiqueta(undefined)} />}
    {selecionado && <Modal open title="Registrar retirada" onClose={() => { if (!gravar.isPending) setSelecionado(undefined) }}
      footer={<Button type="submit" form="leitura-onda-form" loading={gravar.isPending}>Registrar leitura</Button>}>
      <form id="leitura-onda-form" onSubmit={enviar}>
        <p>Pedido {selecionado.pedido.numero} · {selecionado.passo.endereco ?? 'Sem endereço'}</p>
        <p>{selecionado.passo.sku}{selecionado.passo.lote && ' · Lote ' + selecionado.passo.lote} · {selecionado.passo.restante} restantes</p>
        <label className="field"><span className="field__label">Código de barras do produto</span>
          <input required ref={produtoInput} className="field__input" inputMode="numeric" pattern="[0-9]{1,32}" maxLength={32} value={codigo}
            autoFocus onChange={(evento) => setCodigo(evento.target.value)} onKeyDown={(evento) => {
              if (evento.key === 'Enter' && selecionado.pedido.caixaCodigo && !caixaCodigo) {
                evento.preventDefault()
                caixaInput.current?.focus()
              }
            }} />
        </label>
        {selecionado.pedido.caixaCodigo && <label className="field">
          <span className="field__label">Etiqueta da caixa {selecionado.pedido.caixaCodigo}</span>
          <input required ref={caixaInput} className="field__input" maxLength={26} value={caixaCodigo}
            onChange={(evento) => setCaixaCodigo(evento.target.value)} />
        </label>}
        {gravar.error && <p role="alert" className="field-error">{gravar.error.message}</p>}
      </form>
    </Modal>}
  </>
}
