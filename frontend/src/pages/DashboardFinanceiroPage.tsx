import { ArrowDownLeft, ShoppingCart, Wallet } from 'lucide-react'
import { ErrorState } from '../components/ErrorState'
import { PageHeader } from '../components/PageHeader'
import { PeriodoDashboard } from '../components/PeriodoDashboard'
import type { PeriodoSelecionado } from '../components/PeriodoDashboard'
import { Spinner } from '../components/Spinner'
import { ValorBarChart } from '../components/ValorBarChart'
import { useResumoFinanceiro } from '../hooks/useFinanceiro'
import { formatarMoeda } from '../utils/moeda'

export function DashboardFinanceiroPage() {
  return (
    <section className="page">
      <PageHeader title="Financeiro" icon={Wallet} description="Entradas, vendas e total movimentado no período." highlight />
      <PeriodoDashboard>{(periodo) => <MovimentacaoFinanceira periodo={periodo} />}</PeriodoDashboard>
    </section>
  )
}

function MovimentacaoFinanceira({ periodo }: { periodo: PeriodoSelecionado }) {
  const financeiroQuery = useResumoFinanceiro(periodo)
  return (
    <section className="panel" aria-label="Movimentação financeira">
      <h2 className="panel__title">
        <Wallet size={18} aria-hidden="true" /> Movimentação financeira
      </h2>

      {financeiroQuery.isLoading && <Spinner label="Carregando valores..." />}
      {financeiroQuery.isError && (
          <ErrorState
              message="Não foi possível carregar a movimentação financeira."
              onRetry={() => financeiroQuery.refetch()}
          />
      )}
      {financeiroQuery.isSuccess && (
          <>
            <div className="stat-grid stat-grid--mb">
              <div className="stat-card">
                <span className="stat-card__icon"><ArrowDownLeft size={16} aria-hidden="true" /></span>
                <span className="stat-card__label">Entradas (recebimentos)</span>
                <span className="stat-card__value">{formatarMoeda(financeiroQuery.data.entradas)}</span>
                <span className="stat-card__hint">Notas confirmadas no período</span>
              </div>
              <div className="stat-card">
                <span className="stat-card__icon"><ShoppingCart size={16} aria-hidden="true" /></span>
                <span className="stat-card__label">Vendas (pedidos)</span>
                <span className="stat-card__value">{formatarMoeda(financeiroQuery.data.vendas)}</span>
                <span className="stat-card__hint">
                  Físico {formatarMoeda(financeiroQuery.data.vendasFisico)} · Virtual{' '}
                  {formatarMoeda(financeiroQuery.data.vendasVirtual)}
                </span>
              </div>
              <div className="stat-card stat-card--brand">
                <span className="stat-card__icon"><Wallet size={16} aria-hidden="true" /></span>
                <span className="stat-card__label">Total movimentado</span>
                <span className="stat-card__value">{formatarMoeda(financeiroQuery.data.totalMovimentado)}</span>
                <span className="stat-card__hint">Entradas + vendas</span>
              </div>
            </div>

            <ValorBarChart
                titulo="Valor movimentado no período"
                subtitulo={`Total: ${formatarMoeda(financeiroQuery.data.totalMovimentado)}`}
                gradientId="grad-financeiro"
                vazioMensagem="Nenhum valor movimentado. Informe o valor unitário nos recebimentos e confirme-os para ver os valores."
                barras={[
                  {
                    nome: 'Entradas',
                    valor: financeiroQuery.data.entradas,
                    de: '#4ade80',
                    ate: 'var(--color-success)',
                  },
                  {
                    nome: 'Vendas físico',
                    valor: financeiroQuery.data.vendasFisico,
                    de: 'var(--color-chart-navy-light)',
                    ate: 'var(--color-chart-navy)',
                  },
                  {
                    nome: 'Vendas virtual',
                    valor: financeiroQuery.data.vendasVirtual,
                    de: 'var(--color-chart-orange-light)',
                    ate: 'var(--color-accent)',
                  },
                ]}
            />
          </>
      )}
    </section>
  )
}
