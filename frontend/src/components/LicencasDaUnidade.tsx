import { useMutation, useQuery } from '@tanstack/react-query'
import { CreditCard, ExternalLink, RefreshCw } from 'lucide-react'
import { useState } from 'react'
import type { FormEvent } from 'react'
import { comprarLicencas, consultarCompraLicencas, listarLicencas, salvarLimite } from '../api/licencas'
import type { CompraLicencas } from '../api/licencas'
import { formatarMoeda } from '../utils/moeda'
import { Button } from './Button'
import { ErrorState } from './ErrorState'
import { RecordPanelHeader, TablePanel } from './TablePanel'

export { formatarMoeda as moedaLicenca }

const estados: Record<string, [string, string]> = {
  GERANDO: ['Conciliando cobrança', 'warning'], PENDENTE: ['Aguardando Pix', 'info'], PAGA: ['Paga', 'success'],
  VENCIDA: ['Vencida', 'warning'], EM_ANALISE: ['Em análise', 'warning'], ESTORNADA: ['Estornada', 'neutral'],
  ESTORNO_PENDENTE: ['Estorno com vagas em uso', 'warning'], CANCELADA: ['Cancelada', 'neutral'], FALHA: ['Recusada', 'danger'],
  ENVIANDO: ['Conciliando envio', 'warning'], PROCESSANDO: ['Processando', 'info'], CONCLUIDA: ['Concluída', 'success'],
}

export function SituacaoLicenca({ estado }: { estado: string }) {
  const [texto, tom] = estados[estado] ?? [estado, 'neutral']
  return <span className={`badge badge--${tom}`}>{texto}</span>
}

export function HistoricoComprasLicencas({ compras, admin, atualizar }: {
  compras: CompraLicencas[]
  admin: boolean
  atualizar: () => void
}) {
  const consulta = useMutation({ mutationFn: (id: string) => consultarCompraLicencas(id, admin), onSettled: atualizar })
  return <TablePanel title="Compras recentes de licenças" count={compras.length}>
    {consulta.error && <p className="field-error" role="alert">{consulta.error.message}</p>}
    {compras.length === 0 ? <p className="licencas-vazio">Nenhuma compra registrada.</p> :
      <table className="table table--cards" role="table">
        <thead><tr>{admin && <th>Unidade</th>}<th>Solicitada em</th><th>Licenças</th><th>Valor</th><th>Situação</th><th>Ações</th></tr></thead>
        <tbody>{compras.map((compra) => <tr key={compra.id}>
          {admin && <td data-label="Unidade">{compra.unidade}<span className="cell-sub">{compra.solicitante}</span></td>}
          <td data-label="Solicitada em">{new Date(compra.criadoEm).toLocaleString('pt-BR')}</td>
          <td data-label="Licenças">{compra.quantidade}</td>
          <td data-label="Valor">{formatarMoeda(compra.total)}</td>
          <td data-label="Situação"><SituacaoLicenca estado={compra.estado} /></td>
          <td className="table__actions"><div className="licencas-acoes">
            {!admin && compra.linkPagamento && ['PENDENTE', 'VENCIDA'].includes(compra.estado) &&
              <a href={compra.linkPagamento} target="_blank" rel="noreferrer" className="btn btn--secondary btn--sm">
                <ExternalLink size={14} aria-hidden="true" /> Ver cobrança
              </a>}
            {!['PAGA', 'ESTORNADA', 'CANCELADA', 'FALHA'].includes(compra.estado) &&
              <Button variant="ghost" size="sm" iconLeft={<RefreshCw size={14} aria-hidden="true" />}
                disabled={consulta.isPending} onClick={() => consulta.mutate(compra.id)}>Consultar situação</Button>}
          </div></td>
        </tr>)}</tbody>
      </table>}
  </TablePanel>
}

export function LicencasDaUnidade({ unidadeId, unidadeAtual }: { unidadeId?: number; unidadeAtual?: number | null }) {
  const admin = unidadeId !== undefined
  const [quantidade, setQuantidade] = useState(1)
  const [limite, setLimite] = useState('')
  const [editar, setEditar] = useState(false)
  const query = useQuery({
    queryKey: ['licencas', admin ? 'admin' : 'operacao', unidadeId ?? unidadeAtual],
    queryFn: () => listarLicencas(unidadeId),
    refetchInterval: (q) => q.state.data?.compras.some((item) => ['GERANDO', 'PENDENTE', 'EM_ANALISE'].includes(item.estado)) ? 15_000 : false,
  })
  const atual = query.data?.licencas
  const atualizar = () => { void query.refetch() }
  const compra = useMutation({
    mutationFn: ({ id, total, preco }: { id: string; total: number; preco: number }) => comprarLicencas(id, total, preco),
    onSettled: atualizar,
  })
  const ajuste = useMutation({
    mutationFn: (vagas: number) => salvarLimite(unidadeId!, vagas),
    onSuccess: () => { setEditar(false); atualizar() },
  })

  function gerar(evento: FormEvent) {
    evento.preventDefault()
    if (!compra.isPending && atual?.compraDisponivel && atual.precoUnitario != null) {
      compra.mutate({ id: crypto.randomUUID(), total: quantidade, preco: atual.precoUnitario })
    }
  }

  if (query.isPending) return <p role="status">Carregando licenças…</p>
  if (query.isError || !atual) return <ErrorState message="Não foi possível consultar as licenças da unidade." onRetry={atualizar} />

  return <>
    <section className="admin-directory licencas-painel" aria-labelledby="licencas-titulo">
      <RecordPanelHeader title="Licenças de usuário" titleId="licencas-titulo">
        {atual.demonstracao && <span className="badge badge--info">Demonstração</span>}
      </RecordPanelHeader>
      <div className="licencas-conteudo">
        <dl className="licencas-indicadores">
          <div><dt>Contratadas</dt><dd>{atual.contratadas}</dd></div>
          <div><dt>Em uso</dt><dd>{atual.utilizadas}</dd></div>
          <div><dt>Disponíveis</dt><dd>{atual.disponiveis}</dd></div>
        </dl>
        {atual.disponiveis === 0 && <p className="licencas-alerta" role="status">Todas as vagas estão em uso. Inative um usuário ou contrate mais licenças para liberar vagas.</p>}
        {admin && (editar ? <form className="licencas-form" onSubmit={(evento) => { evento.preventDefault(); ajuste.mutate(Number(limite)) }}>
          <label className="field"><span className="field__label">Limite contratado</span>
            <input className="field__input" required type="number" min={Math.max(1, atual.utilizadas)} max={1000000000}
              value={limite} onChange={(evento) => setLimite(evento.target.value)} />
          </label>
          <Button type="submit" loading={ajuste.isPending}>Salvar limite</Button>
          <Button variant="ghost" onClick={() => setEditar(false)}>Cancelar</Button>
          {ajuste.error && <p className="field-error" role="alert">{ajuste.error.message}</p>}
        </form> : <Button variant="secondary" onClick={() => { setLimite(String(atual.contratadas)); setEditar(true) }}>Ajustar limite</Button>)}
        {!admin && (atual.compraDisponivel ? <form className="licencas-form" onSubmit={gerar}>
          <label className="field"><span className="field__label">Licenças adicionais</span>
            <input className="field__input" required type="number" min={1} max={1000}
              value={Number.isNaN(quantidade) ? '' : quantidade} onChange={(evento) => setQuantidade(evento.target.valueAsNumber)} />
          </label>
          <div className="licencas-preco">
            <strong>{formatarMoeda((atual.precoUnitario ?? 0) * (quantidade || 0))}</strong>
            <span>{formatarMoeda(atual.precoUnitario)} por licença</span>
          </div>
          <Button type="submit" iconLeft={<CreditCard size={16} aria-hidden="true" />} loading={compra.isPending}
            disabled={query.data?.compras.some((item) => item.estado === 'GERANDO')}>Gerar cobrança Pix</Button>
          {compra.error && <p className="field-error" role="alert">{compra.error.message}</p>}
        </form> : <p className="cell-sub">{atual.demonstracao ? 'O ambiente de demonstração não gera cobranças.' : 'A compra online ainda está indisponível para esta unidade.'}</p>)}
      </div>
    </section>
    {!atual.demonstracao && <HistoricoComprasLicencas compras={query.data?.compras ?? []} admin={admin} atualizar={atualizar} />}
  </>
}
