import { useEffect, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Boxes } from 'lucide-react'
import { baixarComprovante } from '../api/client'
import { detalhePortal, estadosDevolucao, pedidosPortal, PORTAL, solicitarDevolucao } from '../api/portalCliente'
import { slugDaPagina } from '../auth/rotaUnidade'
import { AlternarTema } from '../components/AlternarTema'
import { Button } from '../components/Button'
import { ErrorState } from '../components/ErrorState'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { StatusBadge } from '../components/StatusBadge'
import { TablePanel } from '../components/TablePanel'
import { formatarDataIso } from '../utils/semana'
import '../styles/portal-cliente.css'

const chave = 'pontewms.portal.' + (slugDaPagina ?? '')
const formatoToken = /^[A-Za-z0-9_-]{43}$/

function tokenInicial() {
  const fragmento = window.location.hash.slice(1)
  if (formatoToken.test(fragmento)) return fragmento
  try { return sessionStorage.getItem(chave) ?? '' } catch { return '' }
}

export function PortalClientePage() {
  const [token, setToken] = useState(tokenInicial)
  const [pagina, setPagina] = useState(0)
  const [busca, setBusca] = useState('')
  const [pedidoId, setPedidoId] = useState<number | null>(null)
  const [solicitando, setSolicitando] = useState(false)
  const cache = useQueryClient()
  const habilitado = !!slugDaPagina && formatoToken.test(token)
  const painel = useQuery({ queryKey: ['portal', 'pedidos', token, pagina, busca],
    enabled: habilitado, queryFn: () => pedidosPortal(token, pagina, busca), retry: false })
  const detalhe = useQuery({ queryKey: ['portal', 'detalhe', token, pedidoId], enabled: habilitado && pedidoId !== null,
    queryFn: () => detalhePortal(token, Number(pedidoId)), retry: false })
  const baixar = useMutation({
    mutationFn: (id: number) => baixarComprovante(`${PORTAL}/pedidos/${id}/comprovante`, token),
  })
  const solicitar = useMutation({
    mutationFn: ({ id, motivo, itens }: { id: number; motivo: string; itens: { produtoId: number; quantidade: number }[] }) =>
      solicitarDevolucao(token, id, motivo, itens),
    onSuccess: () => {
      setSolicitando(false)
      return cache.invalidateQueries({ queryKey: ['portal', 'detalhe', token, pedidoId] })
    },
  })

  useEffect(() => {
    if (!habilitado) return
    try { sessionStorage.setItem(chave, token) } catch { /* O portal continua disponível na página atual. */ }
    if (window.location.hash) window.history.replaceState(window.history.state, '', window.location.pathname + window.location.search)
  }, [habilitado, token])

  const pedido = detalhe.data?.pedido
  return <main className="page portal-cliente">
    <PageHeader title="Portal do cliente" icon={Boxes} description={painel.data?.cliente} highlight>
      <AlternarTema />
      {habilitado && <Button variant="secondary" onClick={() => {
        try { sessionStorage.removeItem(chave) } catch { /* O acesso da página será encerrado. */ }
        setPedidoId(null)
        cache.removeQueries({ queryKey: ['portal'] })
        setToken('')
      }}>Sair do portal</Button>}
    </PageHeader>
    {!habilitado && <section className="panel"><p>Abra o link de acesso enviado pelo armazém para acompanhar os seus pedidos.</p></section>}
    {painel.isError && <ErrorState message={painel.error.message} />}
    {habilitado && painel.isPending && <p role="status">Carregando pedidos…</p>}
    {painel.data && <>
      <form className="panel filters" onSubmit={(e) => {
        e.preventDefault(); setBusca(String(new FormData(e.currentTarget).get('busca')).trim()); setPagina(0)
      }}>
        <label className="field"><span className="field__label">Número do pedido ou código de rastreio</span>
          <input className="field__input" name="busca" type="search" maxLength={120} />
        </label>
        <Button type="submit" variant="secondary">Buscar</Button>
      </form>
      <TablePanel title="Meus pedidos" count={painel.data.pedidos.length}>
        {painel.data.pedidos.length === 0 ? <p>Nenhum pedido encontrado.</p> : (
          <table className="table table--cards" role="table">
            <thead><tr><th>Pedido</th><th>Data</th><th>Situação</th><th>Rastreio</th><th>Ações</th></tr></thead>
            <tbody>{painel.data.pedidos.map((item) => <tr key={item.id}>
              <td data-label="Pedido" className="table__identity">{item.numero}</td>
              <td data-label="Data">{formatarDataIso(item.data)}</td>
              <td data-label="Situação"><StatusBadge status={item.estadoTransporte ?? item.status} /></td>
              <td data-label="Rastreio">{item.rastreio ?? '—'}</td>
              <td className="table__actions"><Button size="sm" variant="secondary" onClick={() => {
                setSolicitando(false); solicitar.reset(); baixar.reset(); setPedidoId(item.id)
              }}>Ver pedido</Button></td>
            </tr>)}</tbody>
          </table>)}
      </TablePanel>
      {(pagina > 0 || painel.data.temMais) && <div className="filters__actions">
        <Button variant="secondary" disabled={pagina === 0} onClick={() => setPagina(pagina - 1)}>Anterior</Button>
        <Button variant="secondary" disabled={!painel.data.temMais} onClick={() => setPagina(pagina + 1)}>Próxima</Button>
      </div>}
    </>}
    <Modal open={pedidoId !== null} title={pedido ? `Pedido ${pedido.numero}` : 'Pedido'} size="wide" onClose={() => setPedidoId(null)}>
      {detalhe.isPending && <p role="status">Carregando pedido…</p>}
      {detalhe.error && <ErrorState message={detalhe.error.message} />}
      {pedido && detalhe.data && <div className="form">
        <div className="filters"><StatusBadge status={pedido.estadoTransporte ?? pedido.status} />
          {pedido.rastreio && <strong>Rastreio {pedido.rastreio}</strong>}
          {pedido.transportadora && <span>{pedido.transportadora}</span>}
        </div>
        {detalhe.data.eventos.length > 0 && <ul>{detalhe.data.eventos.map((evento) => <li key={evento.evento}>
          {evento.evento === 'COLETA' ? 'Coletado' : 'Entregue'} em {new Date(evento.em).toLocaleString('pt-BR')}
        </li>)}</ul>}
        {pedido.comprovante && <div className="form">
          <p>Recebido por <strong>{pedido.recebidoPor}</strong>{pedido.recebidoEm && ` em ${new Date(pedido.recebidoEm).toLocaleString('pt-BR')}`}.</p>
          <Button variant="secondary" loading={baixar.isPending} onClick={() => baixar.mutate(pedido.id)}>Baixar comprovante</Button>
        </div>}
        <h3>Itens do pedido</h3>
        <ul>{detalhe.data.itens.map((item) => <li key={item.produtoId}>{item.descricao} · {item.quantidade}</li>)}</ul>
        {detalhe.data.devolucoes.length > 0 && <>
          <h3>Solicitações de devolução</h3>
          <ul>{detalhe.data.devolucoes.map((d) => <li key={d.id}>#{d.id} · {estadosDevolucao[d.estado]} · {d.motivo}</li>)}</ul>
        </>}
        {detalhe.data.itens.some((item) => item.disponivel > 0) && !solicitando &&
          <Button onClick={() => setSolicitando(true)}>Solicitar devolução</Button>}
        {solicitando && <form className="form" onSubmit={(e) => {
          e.preventDefault()
          const campos = new FormData(e.currentTarget)
          const itens = detalhe.data!.itens.map((item) => ({
            produtoId: item.produtoId, quantidade: Number(campos.get('item-' + item.produtoId) ?? 0),
          })).filter((item) => item.quantidade > 0)
          if (itens.length) solicitar.mutate({ id: pedido.id, motivo: String(campos.get('motivo')).trim(), itens })
        }}>
          {detalhe.data.itens.filter((item) => item.disponivel > 0).map((item) => (
            <label className="field" key={item.produtoId}><span className="field__label">{item.descricao} · até {item.disponivel}</span>
              <input className="field__input" type="number" name={'item-' + item.produtoId}
                min={0} max={item.disponivel} defaultValue={0} />
            </label>
          ))}
          <label className="field"><span className="field__label">Motivo da devolução</span>
            <textarea className="field__input" name="motivo" maxLength={160} rows={3} required />
          </label>
          <div className="filters__actions">
            <Button type="submit" loading={solicitar.isPending}>Enviar solicitação</Button>
            <Button variant="secondary" onClick={() => setSolicitando(false)}>Voltar</Button>
          </div>
        </form>}
        {(solicitar.error || baixar.error) && <p role="alert" className="field-error">{(solicitar.error ?? baixar.error)?.message}</p>}
      </div>}
    </Modal>
  </main>
}
