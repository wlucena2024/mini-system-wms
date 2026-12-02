import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Truck } from 'lucide-react'
import { useSearchParams } from 'react-router-dom'
import { del, get, post, postIdempotente } from '../api/client'
import { SelecionarEntidade } from '../components/SelecionarEntidade'
import { Button } from '../components/Button'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { TablePanel } from '../components/TablePanel'

type Evento = 'COLETA' | 'ENTREGA' | 'OCORRENCIA'
interface Carga {
  id: number; transportadora: string; rastreio: string | null; estado: 'PREPARADA' | 'COLETADA' | 'ENTREGUE'
  expedicoes: number; volumes: number; criadoEm: string
}
interface Expedicao { id: number; pedido: string; transportadora: string | null; volumes: number }
interface Detalhe {
  carga: Carga
  expedicoes: Expedicao[]
  eventos: { evento: Evento; observacao: string | null; registradoEm: string; registradoPor: string }[]
}
const estados = { PREPARADA: 'Preparada', COLETADA: 'Coletada', ENTREGUE: 'Entregue' }
const eventos = { COLETA: 'Coleta', ENTREGA: 'Entrega', OCORRENCIA: 'Ocorrência' }
const BASE = '/cargas'

export function CargasPage() {
  const cache = useQueryClient()
  const [params, setParams] = useSearchParams()
  const pedido = Number(params.get('pedido'))
  const [transportadora, setTransportadora] = useState('')
  const [transportadoraId, setTransportadoraId] = useState<number>()
  const [pagina, setPagina] = useState(0)
  const [selecionada, setSelecionada] = useState<number | null>(null)
  const porPedido = useQuery({ queryKey: ['cargas', 'pedido', pedido], enabled: Number.isSafeInteger(pedido) && pedido > 0,
    queryFn: () => get<{ cargaId: number | null }>(BASE + '/pedidos/' + pedido) })
  const detalheId = selecionada ?? porPedido.data?.cargaId ?? null
  const lista = useQuery({ queryKey: ['cargas', pagina], queryFn: () => get<Carga[]>(BASE, { pagina }) })
  const disponiveis = useQuery({ queryKey: ['cargas', 'expedicoes'], queryFn: () => get<Expedicao[]>(BASE + '/expedicoes') })
  const detalhe = useQuery({ queryKey: ['cargas', 'detalhe', detalheId], enabled: detalheId !== null,
    queryFn: () => get<Detalhe>(BASE + '/' + detalheId) })
  const criar = useMutation({
    mutationFn: (corpo: { transportadora: string; transportadoraId?: number; rastreio: string; expedicoes: number[] }) => postIdempotente<number>(BASE, corpo),
    onSuccess: (id) => { setPagina(0); setSelecionada(id); void cache.invalidateQueries({ queryKey: ['cargas'] }) },
  })
  const registrar = useMutation({
    mutationFn: ({ id, evento, observacao }: { id: number; evento: Evento; observacao?: string }) =>
      postIdempotente<string>(BASE + '/' + id + '/eventos', { evento, observacao }),
    onSuccess: () => cache.invalidateQueries({ queryKey: ['cargas'] }),
  })
  const alterar = useMutation({
    mutationFn: ({ id, expedicao, remover }: { id: number; expedicao: number; remover: boolean }) => {
      const rota = BASE + '/' + id + '/expedicoes/' + expedicao
      return remover ? del<void>(rota) : post<void>(rota)
    },
    onSuccess: () => cache.invalidateQueries({ queryKey: ['cargas'] }),
  })

  function fechar() {
    setSelecionada(null)
    if (params.has('pedido')) setParams({}, { replace: true })
    registrar.reset()
    alterar.reset()
  }

  const atual = detalhe.data?.carga
  const erro = lista.error ?? disponiveis.error ?? porPedido.error ?? criar.error
  return (
    <section className="page">
      <PageHeader title="Cargas e entregas" icon={Truck} description="Agrupe expedições e acompanhe coleta, entrega e ocorrências." highlight />
      {erro && <p role="alert" className="field-error">{erro.message}</p>}
      {porPedido.data?.cargaId === null && <p role="status">Este pedido ainda está sem carga vinculada.</p>}
      <form className="panel" onSubmit={(e) => {
        e.preventDefault()
        const form = e.currentTarget
        const dados = new FormData(form)
        const expedicoes = dados.getAll('expedicao').map(Number)
        if (expedicoes.length) criar.mutate({ transportadora: transportadora.trim(), transportadoraId,
          rastreio: String(dados.get('rastreio')).trim(), expedicoes }, { onSuccess: () => { form.reset(); setTransportadora(''); setTransportadoraId(undefined) } })
      }}>
        <h2 className="panel__title">Preparar carga</h2>
        <div className="filters">
          <label className="field"><span className="field__label">Transportadora</span>
            <input className="field__input" name="transportadora" required maxLength={120} value={transportadora}
              onChange={(e) => { setTransportadora(e.target.value); setTransportadoraId(undefined) }} />
          </label>
          <SelecionarEntidade papel="TRANSPORTADORA" selecionada={transportadoraId} nome={transportadora}
            onChange={(e) => { setTransportadoraId(e?.id); if (e) setTransportadora(e.nome) }} />
          <label className="field"><span className="field__label">Código de rastreio</span>
            <input className="field__input" name="rastreio" maxLength={120} />
          </label>
        </div>
        <fieldset className="form">
          <legend>Expedições disponíveis</legend>
          {disponiveis.data?.length === 0 && <p>Nenhuma expedição concluída está disponível.</p>}
          {disponiveis.data?.map((x) => <label key={x.id}>
            <input type="checkbox" name="expedicao" value={x.id} /> {x.pedido} · {x.volumes} volume(s)
            {x.transportadora && ' · ' + x.transportadora}
          </label>)}
        </fieldset>
        <Button type="submit" disabled={!disponiveis.data?.length} loading={criar.isPending}>Criar carga</Button>
      </form>
      <TablePanel title="Cargas registradas" count={lista.data?.length ?? 0}>
        <table className="table"><thead><tr><th>Carga</th><th>Transportadora</th><th>Rastreio</th>
          <th>Expedições</th><th>Volumes</th><th>Situação</th><th>Ações</th></tr></thead>
          <tbody>{lista.data?.map((c) => <tr key={c.id}>
            <td>#{c.id}</td><td>{c.transportadora}</td><td>{c.rastreio || '—'}</td>
            <td>{c.expedicoes}</td><td>{c.volumes}</td><td>{estados[c.estado]}</td>
            <td><Button variant="secondary" size="sm" onClick={() => setSelecionada(c.id)}>Abrir</Button></td>
          </tr>)}</tbody>
        </table>
      </TablePanel>
      <div className="filters__actions">
        <Button variant="secondary" disabled={pagina === 0} onClick={() => setPagina(pagina - 1)}>Anterior</Button>
        <Button variant="secondary" disabled={lista.data?.length !== 50} onClick={() => setPagina(pagina + 1)}>Próxima</Button>
      </div>
      <Modal open={detalheId !== null} title={'Carga #' + (detalheId ?? '')} onClose={fechar} size="wide">
        {detalhe.isLoading && <p role="status">Carregando carga...</p>}
        {(detalhe.error || registrar.error || alterar.error) && <p role="alert">
          {(detalhe.error ?? registrar.error ?? alterar.error)?.message}
        </p>}
        {atual && <>
          <p>{atual.transportadora} · {estados[atual.estado]}{atual.rastreio && ' · ' + atual.rastreio}</p>
          <h3>Expedições e volumes</h3>
          <ul>{detalhe.data?.expedicoes.map((x) => <li key={x.id}>
            {x.pedido} · {x.volumes} volume(s)
            {atual.estado === 'PREPARADA' && <Button size="sm" variant="ghost" disabled={alterar.isPending}
              onClick={() => alterar.mutate({ id: atual.id, expedicao: x.id, remover: true })}>Remover da carga</Button>}
          </li>)}</ul>
          {atual.estado === 'PREPARADA' && <form className="filters" onSubmit={(e) => {
            e.preventDefault()
            const expediente = Number(new FormData(e.currentTarget).get('documento'))
            if (expediente) alterar.mutate({ id: atual.id, expedicao: expediente, remover: false })
          }}>
            <label className="field"><span className="field__label">Incluir expedição</span>
              <select className="field__input" name="documento" required>
                <option value="">Selecione</option>
                {disponiveis.data?.map((x) => <option key={x.id} value={x.id}>{x.pedido} · {x.volumes} volume(s)</option>)}
              </select>
            </label>
            <Button type="submit" size="sm" variant="secondary" disabled={alterar.isPending}>Incluir</Button>
          </form>}
          <h3>Histórico de transporte</h3>
          <ul>{detalhe.data?.eventos.map((e, indice) => <li key={indice}>
            {eventos[e.evento]} · {new Date(e.registradoEm).toLocaleString('pt-BR')} · {e.registradoPor}
            {e.observacao && <span className="cell-sub">{e.observacao}</span>}
          </li>)}</ul>
          {atual.estado !== 'ENTREGUE' && <Button disabled={registrar.isPending || atual.expedicoes === 0}
            onClick={() => registrar.mutate({ id: atual.id, evento: atual.estado === 'PREPARADA' ? 'COLETA' : 'ENTREGA' })}>
            {atual.estado === 'PREPARADA' ? 'Confirmar coleta' : 'Confirmar entrega'}
          </Button>}
          <form className="filters" onSubmit={(e) => {
            e.preventDefault()
            const form = e.currentTarget
            const observacao = String(new FormData(form).get('observacao')).trim()
            if (observacao) registrar.mutate({ id: atual.id, evento: 'OCORRENCIA', observacao }, { onSuccess: () => { form.reset(); setTransportadora(''); setTransportadoraId(undefined) } })
          }}>
            <label className="field"><span className="field__label">Ocorrência</span>
              <input className="field__input" name="observacao" required maxLength={255} />
            </label>
            <Button type="submit" variant="secondary" disabled={registrar.isPending}>Registrar ocorrência</Button>
          </form>
        </>}
      </Modal>
    </section>
  )
}