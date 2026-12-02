import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Undo2 } from 'lucide-react'
import { get, post, postIdempotente } from '../api/client'
import { useAuth } from '../auth/AuthContext'
import { Button } from '../components/Button'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { PageHeader } from '../components/PageHeader'
import { TablePanel } from '../components/TablePanel'
import { useSaldosEstoque } from '../hooks/useConsultasOperacionais'

type Decisao = 'REINTEGRADA' | 'BAIXADA'
interface PedidoRetorno { id: number; numero: string; itens: { produtoId: number; codigo: string; nome: string; quantidade: number }[] }
interface Retorno {
  id: number; pedidoNumero: string | null; produto: string; quantidade: number; estado: 'QUARENTENA' | Decisao
  motivo: string; registradoEm: string; registradoPor: string; decididoPor: string | null
}
const BASE = '/retornos'

export function RetornosEstoquePage() {
  const cache = useQueryClient()
  const { usuario } = useAuth()
  const [avaria, setAvaria] = useState(false)
  const [numero, setNumero] = useState('')
  const [busca, setBusca] = useState('')
  const [produto, setProduto] = useState('')
  const [quantidade, setQuantidade] = useState('')
  const [motivo, setMotivo] = useState('')
  const [pagina, setPagina] = useState(0)
  const lista = useQuery({ queryKey: ['retornos', pagina], queryFn: () => get<Retorno[]>(BASE, { pagina }) })
  const pedido = useQuery({ queryKey: ['retornos', 'pedido', busca], enabled: !avaria && Boolean(busca),
    queryFn: () => get<PedidoRetorno>(BASE + '/pedidos', { numero: busca }) })
  const produtos = useSaldosEstoque()
  const opcoes = avaria ? produtos.data?.map((p) => ({ produtoId: p.id, codigo: p.codigo, nome: p.nome }))
    : pedido.data?.itens

  const registrar = useMutation({
    mutationFn: () => postIdempotente<number>(BASE, {
      pedidoId: avaria ? null : pedido.data?.id, produtoId: Number(produto), quantidade: Number(quantidade), motivo: motivo.trim(),
    }),
    onSuccess: () => {
      setQuantidade('')
      setMotivo('')
      setPagina(0)
      void cache.invalidateQueries()
    },
  })
  const decidir = useMutation({
    mutationFn: ({ id, destino }: { id: number; destino: Decisao }) => post<void>(BASE + '/' + id + '/decidir', { destino }),
    onSuccess: () => cache.invalidateQueries(),
  })

  return (
    <section className="page">
      <PageHeader title="Devoluções e avarias" icon={Undo2}
        description="Registre itens em quarentena e acompanhe a decisão sobre cada entrada." highlight />
      <section className="panel">
        <label className="field">
          <span className="field__label">Tipo de registro</span>
          <select className="field__input" value={avaria ? 'avaria' : 'devolucao'} onChange={(e) => {
            setAvaria(e.target.value === 'avaria'); setProduto('')
          }}>
            <option value="devolucao">Devolução de pedido</option><option value="avaria">Avaria do estoque</option>
          </select>
        </label>
        {!avaria && <form className="filters" onSubmit={(e) => { e.preventDefault(); setBusca(numero.trim()); setProduto('') }}>
          <label className="field">
            <span className="field__label">Número do pedido expedido</span>
            <input className="field__input" value={numero} required onChange={(e) => { setNumero(e.target.value); setBusca(''); setProduto('') }} />
          </label>
          <Button type="submit" variant="secondary">Consultar pedido</Button>
          {pedido.isError && <p role="alert" className="field-error">{pedido.error.message}</p>}
        </form>}
        {(avaria || pedido.data) && <form className="filters" onSubmit={(e) => {
          e.preventDefault()
          if (avaria || pedido.data) registrar.mutate()
        }}>
          <label className="field"><span className="field__label">Produto</span>
            <select className="field__input" value={produto} required onChange={(e) => setProduto(e.target.value)}>
              <option value="">Selecione</option>
              {opcoes?.map((p) => <option key={p.produtoId} value={p.produtoId}>{p.codigo} · {p.nome}</option>)}
            </select>
          </label>
          <label className="field"><span className="field__label">Quantidade</span>
            <input className="field__input" type="number" min={1} max={2147483647} required
              value={quantidade} onChange={(e) => setQuantidade(e.target.value)} />
          </label>
          <label className="field"><span className="field__label">Motivo</span>
            <input className="field__input" maxLength={160} required value={motivo} onChange={(e) => setMotivo(e.target.value)} />
          </label>
          <Button type="submit" disabled={!motivo.trim()} loading={registrar.isPending}>Enviar para quarentena</Button>
        </form>}
        {registrar.isError && <p role="alert" className="field-error">{registrar.error.message}</p>}
      </section>
      {lista.isError && <ErrorState message="Não foi possível carregar os retornos." onRetry={() => lista.refetch()} />}
      {decidir.isError && <p role="alert" className="field-error">{decidir.error.message}</p>}
      {lista.data?.length === 0 && <EmptyState title="Nenhum registro" message="As devoluções e avarias aparecem aqui." />}
      {lista.data && lista.data.length > 0 && <TablePanel title="Histórico de devoluções e avarias" count={lista.data.length}>
        <table className="table">
          <thead><tr><th>Origem</th><th>Produto</th><th>Qtd.</th><th>Motivo</th><th>Situação</th></tr></thead>
          <tbody>{lista.data.map((r) => <tr key={r.id}>
            <td>{r.pedidoNumero ?? 'Avaria'}</td><td>{r.produto}</td><td>{r.quantidade}</td>
            <td>{r.motivo}<span className="cell-sub">{r.registradoPor} · {new Date(r.registradoEm).toLocaleString('pt-BR')}</span></td>
            <td>{r.estado === 'QUARENTENA' ? 'Quarentena' : r.estado === 'REINTEGRADA' ? 'Reintegrada' : 'Baixada'}
              {r.decididoPor && <span className="cell-sub">{r.decididoPor}</span>}
              {r.estado === 'QUARENTENA' && usuario?.perfil === 'SUPERVISOR' && <div className="filters__actions">
                <Button size="sm" disabled={decidir.isPending} onClick={() => decidir.mutate({ id: r.id, destino: 'REINTEGRADA' })}>Reintegrar</Button>
                <Button size="sm" variant="secondary" disabled={decidir.isPending}
                  onClick={() => decidir.mutate({ id: r.id, destino: 'BAIXADA' })}>Dar baixa</Button>
              </div>}
            </td>
          </tr>)}</tbody>
        </table>
      </TablePanel>}
      <div className="filters__actions">
        <Button variant="secondary" disabled={pagina === 0} onClick={() => setPagina(pagina - 1)}>Anterior</Button>
        <Button variant="secondary" disabled={lista.data?.length !== 50} onClick={() => setPagina(pagina + 1)}>Próxima</Button>
      </div>
    </section>
  )
}