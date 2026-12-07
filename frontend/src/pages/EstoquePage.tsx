import { TablePanel } from '../components/TablePanel'
import { PageHeader } from '../components/PageHeader'
import { Boxes, ScrollText } from 'lucide-react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { temPermissaoTela } from '../auth/permissoesTelas'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { Spinner } from '../components/Spinner'
import { useSaldosEstoque } from '../hooks/useConsultasOperacionais'
import type { SaldoEstoque } from '../hooks/useConsultasOperacionais'
import { formatarCustoUnitario, formatarMoeda } from '../utils/moeda'

/** Estoque baixo quando o disponível não supera o mínimo configurado. */
function isEstoqueBaixo(produto: SaldoEstoque): boolean {
    return produto.estoqueMinimo !== null && produto.saldoDisponivel <= produto.estoqueMinimo
}

export function EstoquePage() {
    const navigate = useNavigate()
    const { usuario } = useAuth()
    const podeVerMovimentacoes = temPermissaoTela(usuario, 'MOVIMENTACOES')
    const query = useSaldosEstoque()
    const [params] = useSearchParams()
    const produtoId = params.get('produto')
    const saldos = (query.data ?? []).filter((produto) => !produtoId || String(produto.id) === produtoId)
    const semCusto = (query.data ?? []).filter((produto) => produto.valorEstoque == null).length
    const valorTotal = (query.data ?? []).reduce((soma, p) => soma + (p.valorEstoque ?? 0), 0)

    return (
        <section className="page">
            <PageHeader title="Estoque" icon={Boxes}>
                {produtoId && <Link to="/estoque" className="btn btn--secondary">Ver todos os produtos</Link>}
            </PageHeader>

            {query.isLoading && <Spinner label="Carregando saldos..." />}

            {query.isError && (
                <ErrorState
                    message="Não foi possível carregar os saldos de estoque."
                    onRetry={() => query.refetch()}
                />
            )}

            {query.isSuccess && saldos.length === 0 && (
                <EmptyState
                    title={produtoId ? 'Produto indisponível' : 'Nenhum produto'}
                    message={produtoId ? 'O saldo deste produto não está disponível.' : 'Cadastre um produto para acompanhar seus saldos de estoque.'}
                />
            )}

            {query.isSuccess && query.data.length > 0 && (
                <div className="stat-grid stat-grid--mb">
                    <div className="stat-card stat-card--brand">
                        <span className="stat-card__label">{semCusto ? 'Valor dos saldos com custo' : 'Valor total em estoque'}</span>
                        <span className="stat-card__value">{formatarMoeda(valorTotal)}</span>
                        <span className="stat-card__hint">{semCusto ? semCusto + ' produto(s) com saldo sem custo registrado' : 'Saldo físico × custo médio'}</span>
                    </div>
                </div>
            )}

            {query.isSuccess && saldos.length > 0 && (
                <TablePanel title="Saldos por produto" count={saldos.length}>
                    <table className="table table--cards" role="table">
                        <thead>
                        <tr>
                            <th>Código</th>
                            <th>Produto</th>
                            <th className="table__num">Físico</th>
                            <th className="table__num">Reservado</th>
                            <th className="table__num">Disponível</th>
                            <th className="table__num">Mínimo</th>
                            <th className="table__num">Custo médio unit.</th>
                            <th className="table__num">Valor em estoque</th>
                            <th>Situação</th>
                            {podeVerMovimentacoes && <th className="table__actions-col">Ações</th>}
                        </tr>
                        </thead>
                        <tbody>
                        {saldos.map((produto) => {
                            const baixo = isEstoqueBaixo(produto)
                            return (
                                <tr key={produto.id} className={baixo ? 'row--alert' : undefined}>
                                    <td data-label="Código"><span className="table__identifier">{produto.codigo}</span></td>
                                    <td className="table__identity" data-label="Produto">{produto.nome}</td>
                                    <td className="table__num" data-label="Físico">{produto.saldoFisico}</td>
                                    <td className="table__num" data-label="Reservado">{produto.saldoReservado}</td>
                                    <td className="table__num" data-label="Disponível">{produto.saldoDisponivel}</td>
                                    <td className="table__num" data-label="Mínimo">{produto.estoqueMinimo ?? '-'}</td>
                                    <td className="table__num" data-label="Custo médio unit.">{formatarCustoUnitario(produto.custoMedioUnitario)}</td>
                                    <td className="table__num" data-label="Valor em estoque">{produto.valorEstoque == null ? 'Sem custo' : formatarMoeda(produto.valorEstoque)}</td>
                                    <td data-label="Situação">
                                        {baixo ? (
                                            <span className="badge badge--warning">Estoque baixo</span>
                                        ) : (
                                            <span className="badge badge--success">Normal</span>
                                        )}
                                    </td>
                                    {podeVerMovimentacoes && <td className="table__actions">
                                        <button
                                            type="button"
                                            className="icon-btn"
                                            aria-label={`Ver movimentações de ${produto.nome}`}
                                            title="Ver movimentações"
                                            onClick={() =>
                                                navigate(`/movimentacoes?produtoId=${produto.id}`)
                                            }
                                        >
                                            <ScrollText size={16} aria-hidden="true" />
                                        </button>
                                    </td>}
                                </tr>
                            )
                        })}
                        </tbody>
                    </table>
                </TablePanel>
            )}
        </section>
    )
}
