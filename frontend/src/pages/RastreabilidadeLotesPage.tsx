import { useState } from 'react'
import type { FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Search } from 'lucide-react'
import { get, postIdempotente } from '../api/client'
import type { PaginaConsulta } from '../api/paginacao'
import { useAuth } from '../auth/AuthContext'
import { temPermissaoTela } from '../auth/permissoesTelas'
import { Button } from '../components/Button'
import { ErrorState } from '../components/ErrorState'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { TablePanel } from '../components/TablePanel'
import { PaginacaoLista } from '../components/PaginacaoLista'
import { useToast } from '../hooks/useToast'

interface Lote {
  id: number
  sku: string
  produto: string
  codigo: string
  validade: string
  fisico: number
  reservado: number
  bloqueadoEm: string | null
  motivo: string | null
}

interface Detalhe {
  lote: Lote
  posicoes: { saldoId: number; endereco: string | null; fisico: number; reservado: number }[]
  reservas: { pedidoId: number; numero: string; cliente: string | null; status: string; quantidade: number }[]
  documentos: { id: number; tipo: 'RECEBIMENTO' | 'PEDIDO'; numero: string; parceiro: string | null; status: string; quantidade: number; ocorridoEm: string }[]
  transferencias: { id: number; origem: string; destino: string; quantidade: number; recebida: number; enviadaEm: string; encerradaEm: string | null }[]
  historico: { bloqueado: boolean; motivo: string; operador: string; ocorridoEm: string }[]
  temMais: boolean
}

interface PreviaRealocacao {
  quantidadeOrigem: number
  disponivel: number
  minimo: number
  podeReduzir: boolean
  temPreparo: boolean
  versaoPreparo: string
}

interface RegistroRealocacao {
  id: number
  loteOrigem: string
  pedidoId: number
  numero: string
  quantidadeOrigem: number
  quantidadeRealocada: number
  destinos: { saldoId: number; lote: string; endereco: string | null; quantidade: number }[]
  reiniciouPreparo: boolean
  motivo: string
  operador: string
  ocorridoEm: string
}

const BASE = '/lotes/rastreabilidade'
const chave = ['rastreabilidade-lotes']
const data = (iso: string) => iso.slice(0, 10).split('-').reverse().join('/')
const dataHora = (iso: string) => data(iso) + ' ' + iso.slice(11, 16)
const unidades = (total: number) => total + (total === 1 ? ' unidade' : ' unidades')
const rotulos: Record<string, string> = {
  RESERVADO: 'Reservado', BAIXADO: 'Baixado', EXPEDIDO: 'Expedido', ABERTO: 'Aberto',
  CONFERIDO: 'Conferido', CONFIRMADO: 'Confirmado', CANCELADO: 'Cancelado', PENDENTE: 'Pendente',
}

export function RastreabilidadeLotesPage() {
  const [params, atualizarParams] = useSearchParams()
  const [sku, setSku] = useState('')
  const [codigo, setCodigo] = useState('')
  const [bloqueados, setBloqueados] = useState(false)
  const [pagina, setPagina] = useState(0)
  const selecionado = Number(params.get('id'))
  const id = Number.isSafeInteger(selecionado) && selecionado > 0 ? selecionado : null
  const lista = useQuery({
    queryKey: [...chave, sku, codigo, bloqueados, pagina],
    queryFn: () => get<Lote[]>(BASE, { sku, codigo, bloqueados, pagina }),
  })
  function selecionar(lote: number | null) {
    const novos = new URLSearchParams(params)
    if (lote) novos.set('id', String(lote))
    else novos.delete('id')
    atualizarParams(novos, { replace: true })
  }
  return <section className="page">
    <PageHeader title="Rastreabilidade de lotes" icon={Search}
      description="Consulte posições, pedidos, recebimentos e transferências por lote." highlight />
    <div className="panel filters">
      <label className="field">
        <span className="field__label">SKU</span>
        <input className="field__input" value={sku} onChange={(e) => { setSku(e.target.value); setPagina(0) }} />
      </label>
      <label className="field">
        <span className="field__label">Código do lote</span>
        <input className="field__input" value={codigo} onChange={(e) => { setCodigo(e.target.value); setPagina(0) }} />
      </label>
      <label>
        <input type="checkbox" checked={bloqueados} onChange={(e) => { setBloqueados(e.target.checked); setPagina(0) }} />
        {' '}Somente bloqueados
      </label>
    </div>
    <TablePanel title="Lotes" count={lista.data?.length ?? 0}>
      {lista.isLoading && <p role="status">Carregando lotes…</p>}
      {lista.error && <ErrorState message={lista.error.message} onRetry={() => lista.refetch()} />}
      {lista.data?.length === 0 && <p>Nenhum lote encontrado nesta página.</p>}
      {Boolean(lista.data?.length) && <table className="table">
        <thead><tr><th>Produto</th><th>Lote</th><th>Validade</th><th>Saldo físico</th><th>Reservado</th><th>Bloqueio</th><th>Ações</th></tr></thead>
        <tbody>{lista.data?.map((lote) => <tr key={lote.id}>
          <td>{lote.sku}<span className="cell-sub">{lote.produto}</span></td>
          <td>{lote.codigo}</td><td>{data(lote.validade)}</td><td>{lote.fisico}</td><td>{lote.reservado}</td>
          <td>{lote.bloqueadoEm ? <strong className="field-error">Bloqueado</strong> : 'Sem bloqueio'}</td>
          <td><Button variant="secondary" size="sm" onClick={() => selecionar(lote.id)}>Rastrear</Button></td>
        </tr>)}</tbody>
      </table>}
    </TablePanel>
    <Paginacao pagina={pagina} temMais={lista.data?.length === 50} mudar={setPagina} />
    {id !== null && <DetalheLote key={id} id={id} fechar={() => selecionar(null)} />}
  </section>
}

function Paginacao({ pagina, temMais, mudar }: { pagina: number; temMais: boolean; mudar: (pagina: number) => void }) {
  if (!pagina && !temMais) return null
  return <div className="filters__actions">
    <Button variant="secondary" disabled={!pagina} onClick={() => mudar(pagina - 1)}>Anterior</Button>
    <Button variant="secondary" disabled={!temMais} onClick={() => mudar(pagina + 1)}>Próxima</Button>
  </div>
}

function DetalheLote({ id, fechar }: { id: number; fechar: () => void }) {
  const [pagina, setPagina] = useState(0)
  const [motivo, setMotivo] = useState('')
  const [alvo, setAlvo] = useState<{ pedidoId: number; numero: string } | null>(null)
  const { usuario } = useAuth()
  const verPedidos = temPermissaoTela(usuario, 'PEDIDOS')
  const cache = useQueryClient()
  const detalhe = useQuery({
    queryKey: [...chave, id, pagina],
    queryFn: () => get<Detalhe>(BASE + '/' + id, { pagina }),
  })
  const decisao = useMutation({
    mutationFn: (bloqueado: boolean) => postIdempotente<Lote>(BASE + '/' + id + '/decidir', { bloqueado, motivo: motivo.trim() }),
    onSuccess: async () => {
      setMotivo('')
      setPagina(0)
      await Promise.all([chave, ['lotes'], ['alertas'], ['transferencias'], ['coletor-saida']]
        .map((queryKey) => cache.invalidateQueries({ queryKey })))
    },
  })
  const d = detalhe.data
  const hoje = new Intl.DateTimeFormat('sv-SE', { timeZone: 'America/Sao_Paulo' }).format(new Date())
  const podeRealocar = usuario?.perfil === 'SUPERVISOR' && verPedidos
    && d && (d.lote.bloqueadoEm !== null || d.lote.validade < hoje)
  function confirmar(evento: FormEvent) {
    evento.preventDefault()
    if (d && motivo.trim()) decisao.mutate(!d.lote.bloqueadoEm)
  }

  return <Modal open size="wide" title={d ? 'Lote ' + d.lote.codigo + ' · ' + d.lote.sku : 'Rastreabilidade do lote'}
    onClose={() => { if (!decisao.isPending) fechar() }}>
    {detalhe.isLoading && <p role="status">Carregando rastreabilidade…</p>}
    {detalhe.error && <ErrorState message={detalhe.error.message} onRetry={() => detalhe.refetch()} />}
    {d && <>
      <p><strong>{d.lote.produto}</strong> · Validade {data(d.lote.validade)} · {d.lote.fisico} no estoque · {d.lote.reservado} reservadas</p>
      {d.lote.bloqueadoEm && <p className="field-error"><strong>Bloqueado em {dataHora(d.lote.bloqueadoEm)}</strong> · {d.lote.motivo}</p>}
      {usuario?.perfil === 'SUPERVISOR' && <form className="filters" onSubmit={confirmar}>
        <label className="field">
          <span className="field__label">{d.lote.bloqueadoEm ? 'Motivo da liberação' : 'Motivo do bloqueio nesta unidade'}</span>
          <input className="field__input" value={motivo} maxLength={160} required
            onChange={(e) => setMotivo(e.target.value)} disabled={decisao.isPending} />
        </label>
        <div className="filters__actions">
          <Button type="submit" disabled={!motivo.trim()} loading={decisao.isPending}>
            {d.lote.bloqueadoEm ? 'Liberar lote' : 'Bloquear lote'}
          </Button>
        </div>
        {decisao.error && <p role="alert" className="field-error">{decisao.error.message}</p>}
      </form>}
      <TablePanel title="Posições" count={d.posicoes.length}>
        <table className="table">
          <thead><tr><th>Posição</th><th>Saldo físico</th><th>Reservado</th></tr></thead>
          <tbody>{d.posicoes.map((p) => <tr key={p.saldoId}>
            <td><Link to={'/estoque/lotes?saldo=' + p.saldoId}>{p.endereco ?? 'Sem endereço'}</Link></td>
            <td>{p.fisico}</td><td>{p.reservado}</td>
          </tr>)}</tbody>
        </table>
      </TablePanel>
      <TablePanel title="Pedidos com reserva" count={d.reservas.length}>
        {d.reservas.length ? <table className="table">
          <thead><tr><th>Pedido</th><th>Cliente</th><th>Status</th><th>Quantidade</th>{podeRealocar && <th>Ações</th>}</tr></thead>
          <tbody>{d.reservas.map((r) => <tr key={r.pedidoId}>
            <td>{verPedidos ? <Link to={'/pedidos?pedido=' + r.pedidoId}>{r.numero}</Link> : r.numero}</td>
            <td>{r.cliente ?? '—'}</td><td>{rotulos[r.status] ?? r.status}</td><td>{r.quantidade}</td>
            {podeRealocar && <td>{r.status === 'RESERVADO' && <Button size="sm" variant="secondary"
              onClick={() => setAlvo(r)}>Realocar</Button>}</td>}
          </tr>)}</tbody>
        </table> : <p>Nenhuma reserva nesta página.</p>}
      </TablePanel>
      {alvo && podeRealocar && <RealocarReserva key={alvo.pedidoId} lote={d.lote} pedido={alvo.pedidoId}
        numero={alvo.numero} fechar={() => setAlvo(null)} />}
      <HistoricoRealocacoes lote={d.lote.id} verPedidos={verPedidos} />
      <TablePanel title="Recebimentos e saídas" count={d.documentos.length}>
        {d.documentos.length ? <table className="table">
          <thead><tr><th>Tipo</th><th>Documento</th><th>Fornecedor / cliente</th><th>Status</th><th>Quantidade líquida</th><th>Data</th></tr></thead>
          <tbody>{d.documentos.map((doc) => <tr key={doc.tipo + doc.id}>
            <td>{doc.tipo === 'RECEBIMENTO' ? 'Recebimento' : 'Pedido'}</td>
            <td>{doc.tipo === 'PEDIDO' && verPedidos ? <Link to={'/pedidos?pedido=' + doc.id}>{doc.numero}</Link> : doc.numero}</td>
            <td>{doc.parceiro ?? '—'}</td><td>{rotulos[doc.status] ?? doc.status}</td><td>{doc.quantidade}</td><td>{dataHora(doc.ocorridoEm)}</td>
          </tr>)}</tbody>
        </table> : <p>Nenhum documento nesta página.</p>}
      </TablePanel>
      <TablePanel title="Transferências entre unidades" count={d.transferencias.length}>
        {d.transferencias.length ? <table className="table">
          <thead><tr><th>Transferência</th><th>Origem</th><th>Destino</th><th>Enviadas</th><th>Recebidas</th><th>Envio</th><th>Status</th></tr></thead>
          <tbody>{d.transferencias.map((t) => <tr key={t.id}>
            <td>#{t.id}</td><td>{t.origem}</td><td>{t.destino}</td><td>{t.quantidade}</td><td>{t.recebida}</td><td>{dataHora(t.enviadaEm)}</td>
            <td>{t.encerradaEm ? 'Encerrada' : 'Em trânsito'}</td>
          </tr>)}</tbody>
        </table> : <p>Nenhuma transferência nesta página.</p>}
      </TablePanel>
      <TablePanel title="Histórico de bloqueios" count={d.historico.length}>
        {d.historico.length ? <table className="table">
          <thead><tr><th>Decisão</th><th>Motivo</th><th>Operador</th><th>Data</th></tr></thead>
          <tbody>{d.historico.map((h) => <tr key={h.ocorridoEm + h.bloqueado}>
            <td>{h.bloqueado ? 'Bloqueio' : 'Liberação'}</td><td>{h.motivo}</td><td>{h.operador}</td><td>{dataHora(h.ocorridoEm)}</td>
          </tr>)}</tbody>
        </table> : <p>Nenhuma decisão nesta página.</p>}
      </TablePanel>
      <Paginacao pagina={pagina} temMais={d.temMais} mudar={setPagina} />
    </>}
  </Modal>
}

function RealocarReserva({ lote, pedido, numero, fechar }: { lote: Lote; pedido: number; numero: string; fechar: () => void }) {
  const rota = `${BASE}/${lote.id}/reservas/${pedido}/realocacao`
  const previa = useQuery({
    queryKey: [...chave, lote.id, 'previa', pedido],
    queryFn: () => get<PreviaRealocacao>(rota),
    retry: false,
  })

  return <section className="panel" aria-label={'Realocar pedido ' + numero}>
    <h3 className="panel__title">Realocar reserva do pedido {numero}</h3>
    {previa.isLoading && <p role="status">Consultando a reserva e os lotes disponíveis…</p>}
    {previa.error && <ErrorState message={previa.error.message} onRetry={() => previa.refetch()} />}
    {previa.data && <FormularioRealocacao key={previa.data.versaoPreparo + ':' + previa.data.quantidadeOrigem}
      rota={rota} previa={previa.data} atualizar={() => previa.refetch()} fechar={fechar} />}
    {!previa.data && <Button variant="secondary" onClick={fechar}>Fechar realocação</Button>}
  </section>
}

function FormularioRealocacao({ rota, previa, atualizar, fechar }: {
  rota: string; previa: PreviaRealocacao; atualizar: () => void; fechar: () => void
}) {
  const cache = useQueryClient()
  const { showToast } = useToast()
  const maximo = Math.min(previa.quantidadeOrigem, previa.disponivel)
  const [quantidade, setQuantidade] = useState(String(previa.quantidadeOrigem))
  const [motivo, setMotivo] = useState('')
  const [devolucaoConfirmada, setDevolucaoConfirmada] = useState(false)
  const enviar = useMutation({
    mutationFn: () => postIdempotente<RegistroRealocacao>(rota, {
      quantidadeOrigem: previa.quantidadeOrigem, quantidadeRealocada: Number(quantidade),
      versaoPreparo: previa.versaoPreparo, devolucaoConfirmada, motivo: motivo.trim(),
    }),
    onSuccess: (registro) => {
      showToast(registro.reiniciouPreparo ? 'Reserva atualizada. O pedido voltou à separação.' : 'Reserva atualizada.', 'success')
      fechar()
      const consultas = [chave, ['lotes'], ['pedidos'], ['produtos'], ['alertas'], ['coletor-saida'], ['checkout'],
        ['dashboard'], ['expedicoes'], ['fila-operacional'], ['movimentacoes']]
      void Promise.all(consultas.map((queryKey) => cache.invalidateQueries({ queryKey })))
    },
  })

  const total = Number(quantidade)
  const reduzPedido = previa.podeReduzir && quantidade !== '' && total >= previa.minimo && total < previa.quantidadeOrigem
  const podeConfirmar = quantidade !== '' && Number.isInteger(total) && total >= previa.minimo && total <= maximo
    && motivo.trim() !== '' && (!previa.temPreparo || devolucaoConfirmada)
  return <form className="form" onSubmit={(evento) => {
    evento.preventDefault()
    if (podeConfirmar && !enviar.isPending) enviar.mutate()
  }}>
    <div>
      <strong>{unidades(previa.quantidadeOrigem)} em reserva neste lote</strong>
      <span className="cell-sub">Saldo livre de {unidades(previa.disponivel)} em lotes válidos.</span>
      <span className="cell-sub">A reserva usa primeiro os lotes válidos que vencem mais cedo.</span>
    </div>
    {!previa.podeReduzir && <p className="field__hint">O pedido possui faturamento ou confirmação do ERP e exige a quantidade original.</p>}
    {maximo < previa.minimo && <p className="field-error" role="status">Saldo elegível insuficiente para atender à quantidade mínima.</p>}
    <label className="field">
      <span className="field__label">Quantidade a reservar em outros lotes</span>
      <input className="field__input" type="number" min={previa.minimo} max={maximo} step={1} required
        value={quantidade} onChange={(e) => setQuantidade(e.target.value)} disabled={enviar.isPending || maximo < previa.minimo} />
    </label>
    {reduzPedido && <span className="field-error">O pedido será reduzido em {unidades(previa.quantidadeOrigem - total)}.</span>}
    <label className="field">
      <span className="field__label">Motivo</span>
      <input className="field__input" value={motivo} onChange={(e) => setMotivo(e.target.value)} maxLength={160}
        required disabled={enviar.isPending} />
    </label>
    {previa.temPreparo && <div>
      <label>
        <input type="checkbox" checked={devolucaoConfirmada} onChange={(e) => setDevolucaoConfirmada(e.target.checked)}
          disabled={enviar.isPending} /> Confirmei a devolução dos itens separados às posições de origem e desfiz os volumes deste pedido.
      </label>
      <span className="cell-sub">O pedido voltará à separação e precisará de nova leitura e conferência.</span>
    </div>}
    {enviar.error && <p role="alert" className="field-error">{enviar.error.message}</p>}
    <div className="filters__actions">
      <Button variant="secondary" disabled={enviar.isPending} onClick={fechar}>Cancelar</Button>
      {enviar.error && <Button variant="secondary" onClick={atualizar}>Atualizar prévia</Button>}
      <Button type="submit" disabled={!podeConfirmar} loading={enviar.isPending}>Confirmar realocação</Button>
    </div>
  </form>
}

function HistoricoRealocacoes({ lote, verPedidos }: { lote: number; verPedidos: boolean }) {
  const [pagina, setPagina] = useState(0)
  const consulta = useQuery({
    queryKey: [...chave, lote, 'realocacoes', pagina],
    queryFn: () => get<PaginaConsulta<RegistroRealocacao>>(`${BASE}/${lote}/realocacoes`, { pagina }),
  })
  const registros = consulta.data?.registros ?? []

  return <TablePanel title="Realocações de reserva" count={registros.length}>
    {consulta.isLoading && <p role="status">Carregando realocações…</p>}
    {consulta.error && <ErrorState message={consulta.error.message} onRetry={() => consulta.refetch()} />}
    {consulta.isSuccess && registros.length === 0 && <p>Nenhuma realocação registrada nesta página.</p>}
    {registros.length > 0 && <table className="table">
      <thead><tr><th>Pedido</th><th>Lote de origem</th><th>Destinos</th><th>Redução</th><th>Motivo e operador</th></tr></thead>
      <tbody>{registros.map((r) => <tr key={r.id}>
        <td>{verPedidos ? <Link to={'/pedidos?pedido=' + r.pedidoId}>{r.numero}</Link> : r.numero}</td>
        <td>{r.loteOrigem} · {r.quantidadeOrigem}</td>
        <td>{r.destinos.length ? r.destinos.map((d) => <span className="cell-sub" key={d.saldoId}>
          {d.lote} · {d.endereco ?? 'Sem endereço'} · {d.quantidade}
        </span>) : '—'}</td>
        <td>{r.quantidadeOrigem - r.quantidadeRealocada}
          {r.reiniciouPreparo && <span className="cell-sub">Preparo reiniciado</span>}</td>
        <td>{r.motivo}<span className="cell-sub">{r.operador} · {dataHora(r.ocorridoEm)}</span></td>
      </tr>)}</tbody>
    </table>}
    <PaginacaoLista pagina={pagina} temMais={consulta.data?.temMais} carregando={consulta.isFetching} mudar={setPagina} />
  </TablePanel>
}

