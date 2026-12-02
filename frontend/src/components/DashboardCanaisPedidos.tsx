import { ChartColumn } from 'lucide-react'
import { ErrorState } from './ErrorState'
import { PedidosBarChart } from './PedidosBarChart'
import { PeriodoDashboard } from './PeriodoDashboard'
import type { PeriodoSelecionado } from './PeriodoDashboard'
import { Spinner } from './Spinner'
import { useRelatorioPedidos } from '../hooks/usePedidos'

export function DashboardCanaisPedidos() {
  return (
    <PeriodoDashboard titulo="Período dos pedidos físicos e virtuais">
      {(periodo) => <Canais periodo={periodo} />}
    </PeriodoDashboard>
  )
}

function Canais({ periodo }: { periodo: PeriodoSelecionado }) {
  const relatorioQuery = useRelatorioPedidos(periodo)
  return (
    <section className="panel" aria-label="Balanço de pedidos">
      <h2 className="panel__title"><ChartColumn size={18} aria-hidden="true" /> Pedidos físicos e virtuais</h2>

      {relatorioQuery.isLoading && <Spinner label="Carregando relatório..." />}
      {relatorioQuery.isError && (
          <ErrorState
              message="Não foi possível carregar o relatório de pedidos."
              onRetry={() => relatorioQuery.refetch()}
          />
      )}
      {relatorioQuery.isSuccess && (
          <div className="chart-grid">
            <PedidosBarChart
                titulo="Quantidade de pedidos"
                unidade="pedidos"
                fisico={relatorioQuery.data.qtdFisico}
                virtual={relatorioQuery.data.qtdVirtual}
                gradientId="grad-pedidos"
            />
            <PedidosBarChart
                titulo="Total de unidades"
                unidade="unidades"
                fisico={relatorioQuery.data.totalUnidadesFisico}
                virtual={relatorioQuery.data.totalUnidadesVirtual}
                gradientId="grad-unidades"
            />
          </div>
      )}
    </section>
  )
}
