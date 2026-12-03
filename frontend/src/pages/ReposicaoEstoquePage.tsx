import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { ArrowLeftRight } from 'lucide-react'
import { get } from '../api/client'
import { Button } from '../components/Button'
import { ErrorState } from '../components/ErrorState'
import { PageHeader } from '../components/PageHeader'
import { TablePanel } from '../components/TablePanel'

interface Sugestao {
  sku: string
  produto: string
  produtoLocalId: number
  outraUnidadeId: number
  outraUnidade: string
  direcao: 'ENVIAR' | 'RECEBER'
  faltante: number
  excedente: number
  quantidade: number
  controlaLote: boolean
}

export function ReposicaoEstoquePage() {
  const [busca, setBusca] = useState('')
  const [pagina, setPagina] = useState(0)
  const consulta = useQuery({ queryKey: ['transferencias', 'reposicao', busca, pagina],
    queryFn: () => get<{ sugestoes: Sugestao[]; temMais: boolean }>('/transferencias/reposicao', { busca, pagina }),
    refetchOnMount: 'always',
  })
  return <section className="page">
    <PageHeader title="Reposição de estoque" icon={ArrowLeftRight}
      description="Consulte opções de transferência para cobrir faltas sem comprometer o mínimo da origem." />
    <div className="panel filters">
      <label className="field"><span className="field__label">Buscar por SKU ou nome</span>
        <input className="field__input" type="search" value={busca} onChange={(e) => { setBusca(e.target.value); setPagina(0) }} />
      </label>
      <Button variant="secondary" loading={consulta.isFetching} onClick={() => void consulta.refetch()}>Atualizar saldos</Button>
    </div>
    <TablePanel title="Sugestões de transferência" count={consulta.data?.sugestoes.length ?? 0}>
      {consulta.error && <ErrorState message={consulta.error.message} onRetry={() => consulta.refetch()} />}
      {consulta.data?.sugestoes.length === 0 && <p>Nenhuma sugestão nos produtos desta página.</p>}
      {Boolean(consulta.data?.sugestoes.length) && <table className="table">
        <thead><tr><th>Produto</th><th>Unidade</th><th>Direção</th><th>Falta no destino</th><th>Excedente na origem</th>
          <th>Sugerido</th><th>Ação</th></tr></thead>
        <tbody>{consulta.data?.sugestoes.map((s) => <tr key={s.produtoLocalId + '-' + s.outraUnidadeId + s.direcao}>
          <td>{s.sku}<span className="cell-sub">{s.produto}</span></td><td>{s.outraUnidade}</td>
          <td>{s.direcao === 'ENVIAR' ? 'Enviar' : 'Receber'}</td><td>{s.faltante}</td><td>{s.excedente}</td><td>{s.quantidade}</td>
          <td>{s.direcao === 'ENVIAR' ? <Link className="btn btn--secondary btn--sm"
            to={'/estoque/transferencias?' + new URLSearchParams({ produto: String(s.produtoLocalId),
              destino: String(s.outraUnidadeId), quantidade: String(s.quantidade) }).toString()}>Preparar envio</Link>
            : 'Envio pela origem'}
            {s.controlaLote && <span className="cell-sub">Confirme o lote na origem e divida o envio se necessário.</span>}
          </td>
        </tr>)}</tbody>
      </table>}
      {Boolean(consulta.data?.sugestoes.length) && <p className="field__hint">Cada sugestão é uma alternativa para o saldo consultado. Confira o saldo antes de confirmar o envio.</p>}
    </TablePanel>
    {(pagina > 0 || consulta.data?.temMais) && <div className="filters__actions">
      <Button variant="secondary" disabled={!pagina || consulta.isFetching} onClick={() => setPagina(pagina - 1)}>Anterior</Button>
      <span>Página de produtos {pagina + 1}</span>
      <Button variant="secondary" disabled={!consulta.data?.temMais || consulta.isFetching} onClick={() => setPagina(pagina + 1)}>Próxima</Button>
    </div>}
  </section>
}
