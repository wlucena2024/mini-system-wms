import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { get, put } from '../api/client'
import { estadosDevolucao } from '../api/portalCliente'
import type { EstadoDevolucao, SolicitacaoDevolucao } from '../api/portalCliente'
import { useAuth } from '../auth/AuthContext'
import { Button } from './Button'
import { Modal } from './Modal'
import { TablePanel } from './TablePanel'

interface Lote { saldoId: number; lote: string; devolvivel: number }
interface Item { produtoId: number; descricao: string; quantidade: number; controlaLote: boolean; lotes: Lote[] }
interface Detalhe { solicitacao: SolicitacaoDevolucao; itens: Item[] }
type Recebido = { produtoId: number; quantidade: number; saldoLoteId: number | null }
const BASE = '/retornos/solicitacoes'

export function SolicitacoesDevolucao() {
  const { usuario } = useAuth()
  const cache = useQueryClient()
  const [estado, setEstado] = useState<EstadoDevolucao | ''>('SOLICITADA')
  const [pagina, setPagina] = useState(0)
  const [id, setId] = useState<number | null>(null)
  const [erroQuantidades, setErroQuantidades] = useState('')
  const lista = useQuery({ queryKey: ['retornos', 'solicitacoes', estado, pagina],
    queryFn: () => get<SolicitacaoDevolucao[]>(BASE, { estado: estado || undefined, pagina }) })
  const detalhe = useQuery({ queryKey: ['retornos', 'solicitacao', id], enabled: id !== null,
    queryFn: () => get<Detalhe>(BASE + '/' + id) })
  const atualizar = () => cache.invalidateQueries({ queryKey: ['retornos'] })
  const decidir = useMutation({ mutationFn: ({ item, aprovada }: { item: number; aprovada: boolean }) =>
    put<void>(BASE + '/' + item + '/decisao', { aprovada }), onSuccess: atualizar })
  const receber = useMutation({ mutationFn: ({ item, itens }: { item: number; itens: Recebido[] }) =>
    put<void>(BASE + '/' + item + '/recebimento', { itens }), onSuccess: atualizar })
  const atual = detalhe.data

  return <section className="panel form">
    <div className="filters">
      <label className="field"><span className="field__label">Status da solicitação</span>
        <select className="field__input" value={estado} onChange={(e) => { setEstado(e.target.value as EstadoDevolucao | ''); setPagina(0) }}>
          <option value="">Todas</option>
          {Object.entries(estadosDevolucao).map(([valor, rotulo]) => <option key={valor} value={valor}>{rotulo}</option>)}
        </select>
      </label>
    </div>
    <TablePanel title="Solicitações de devolução" count={lista.data?.length ?? 0}>
      {lista.isPending && <p role="status">Carregando solicitações…</p>}
      {lista.error && <p role="alert" className="field-error">{lista.error.message}</p>}
      {lista.data?.length === 0 && <p>Nenhuma solicitação neste filtro.</p>}
      {!!lista.data?.length && <table className="table table--cards" role="table">
        <thead><tr><th>Solicitação</th><th>Pedido</th><th>Motivo</th><th>Situação</th><th>Ação</th></tr></thead>
        <tbody>{lista.data.map((item) => <tr key={item.id}>
          <td data-label="Solicitação">#{item.id}</td><td data-label="Pedido">{item.pedido}</td>
          <td data-label="Motivo">{item.motivo}</td><td data-label="Situação">{estadosDevolucao[item.estado]}</td>
          <td className="table__actions"><Button size="sm" variant="secondary" onClick={() => {
            decidir.reset(); receber.reset(); setErroQuantidades(''); setId(item.id)
          }}>Abrir</Button></td>
        </tr>)}</tbody>
      </table>}
    </TablePanel>
    {(pagina > 0 || lista.data?.length === 50) && <div className="filters__actions">
      <Button variant="secondary" disabled={pagina === 0} onClick={() => setPagina(pagina - 1)}>Anterior</Button>
      <Button variant="secondary" disabled={lista.data?.length !== 50} onClick={() => setPagina(pagina + 1)}>Próxima</Button>
    </div>}
    <Modal open={id !== null} title={`Solicitação de devolução #${id ?? ''}`} onClose={() => setId(null)} size="wide">
      {detalhe.isPending && <p role="status">Carregando solicitação…</p>}
      {(detalhe.error || decidir.error || receber.error) && <p role="alert" className="field-error">
        {(detalhe.error ?? decidir.error ?? receber.error)?.message}
      </p>}
      {atual && <div className="form">
        <p><strong>Pedido {atual.solicitacao.pedido}</strong> · {estadosDevolucao[atual.solicitacao.estado]}</p>
        <p>{atual.solicitacao.motivo}</p>
        <ul>{atual.itens.map((item) => <li key={item.produtoId}>{item.descricao} · {item.quantidade}</li>)}</ul>
        {atual.solicitacao.estado === 'SOLICITADA' && usuario?.perfil === 'SUPERVISOR' &&
          <div className="filters__actions">
            <Button disabled={decidir.isPending} onClick={() => decidir.mutate({ item: atual.solicitacao.id, aprovada: true })}>Aprovar</Button>
            <Button variant="secondary" disabled={decidir.isPending} onClick={() => decidir.mutate({ item: atual.solicitacao.id, aprovada: false })}>Recusar</Button>
          </div>}
        {atual.solicitacao.estado === 'APROVADA' && <form className="form" onSubmit={(e) => {
          e.preventDefault()
          setErroQuantidades('')
          const campos = new FormData(e.currentTarget)
          const itens = atual.itens.flatMap<Recebido>((item) => item.controlaLote
            ? item.lotes.map((lote) => ({
              produtoId: item.produtoId,
              quantidade: Number(campos.get(`${item.produtoId}-${lote.saldoId}`) ?? 0),
              saldoLoteId: lote.saldoId,
            })).filter((lote) => lote.quantidade > 0)
            : [{ produtoId: item.produtoId, quantidade: item.quantidade, saldoLoteId: null }])
          if (atual.itens.some((item) => itens.filter((r) => r.produtoId === item.produtoId)
            .reduce((total, r) => total + r.quantidade, 0) !== item.quantidade)) {
            setErroQuantidades('Distribua entre os lotes toda a quantidade aprovada de cada produto.')
            return
          }
          receber.mutate({ item: atual.solicitacao.id, itens })
        }}>
          <p>Registre a entrada em quarentena quando a mercadoria estiver na unidade.</p>
          {atual.itens.filter((item) => item.controlaLote).map((item) => <fieldset key={item.produtoId}>
            <legend>{item.descricao} · {item.quantidade} a receber</legend>
            {item.lotes.length === 0 && <p>Nenhum lote com saldo devolvível.</p>}
            <div className="filters">{item.lotes.map((lote) => <label key={lote.saldoId} className="field">
              <span className="field__label">Lote {lote.lote} · até {lote.devolvivel}</span>
              <input className="field__input" type="number" name={`${item.produtoId}-${lote.saldoId}`}
                min={0} max={lote.devolvivel} defaultValue={0} />
            </label>)}</div>
          </fieldset>)}
          {erroQuantidades && <p role="alert" className="field-error">{erroQuantidades}</p>}
          <Button type="submit" loading={receber.isPending}>Receber em quarentena</Button>
        </form>}
      </div>}
    </Modal>
  </section>
}
