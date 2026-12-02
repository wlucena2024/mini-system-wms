import { AlertTriangle, Boxes, ClipboardCheck, Package, PackageCheck, Wallet } from 'lucide-react'
import { ErrorState } from '../components/ErrorState'
import { CartaoIndicador, formatarQuantidade, ProgressoIndicador } from '../components/IndicadoresDashboard'
import { PageHeader } from '../components/PageHeader'
import { Spinner } from '../components/Spinner'
import { useAcuracidadeEstoque } from '../hooks/useDashboard'
import { formatarMoeda } from '../utils/moeda'

const percentual = new Intl.NumberFormat('pt-BR', { style: 'percent', maximumFractionDigits: 1 })

export function DashboardEstoquePage() {
  const consulta = useAcuracidadeEstoque()
  const estoque = consulta.data

  return (
    <section className="page">
      <PageHeader title="Acuracidade de estoque" icon={ClipboardCheck}
        description="Compare as contagens aprovadas com o saldo registrado e acompanhe o valor do estoque." highlight />
      {consulta.isPending && <Spinner label="Carregando indicadores de estoque..." />}
      {consulta.isError && <ErrorState message="Não foi possível carregar os indicadores de estoque." onRetry={() => consulta.refetch()} />}
      {estoque && <>
        <section className="stat-grid" aria-label="Indicadores de estoque">
          <CartaoIndicador titulo="Acuracidade" icon={ClipboardCheck}
            valor={estoque.inventariados ? percentual.format(estoque.semDivergencia / estoque.inventariados) : '—'}
            detalhe={estoque.inventariados ? 'Produtos contados sem divergência' : 'Sem contagens aprovadas'} />
          <CartaoIndicador titulo="Produtos cadastrados" icon={Package} valor={formatarQuantidade(estoque.produtos)} />
          <CartaoIndicador titulo="Unidades em estoque" icon={Boxes} valor={formatarQuantidade(estoque.unidades)} />
          <CartaoIndicador titulo="Unidades reservadas" icon={PackageCheck} valor={formatarQuantidade(estoque.reservadas)} />
          <CartaoIndicador titulo="Valor do estoque a custo" icon={Wallet}
            valor={estoque.semCusto > 0 && estoque.valor === 0 ? '—' : formatarMoeda(estoque.valor)}
            detalhe={estoque.semCusto > 0 ? `${formatarQuantidade(estoque.semCusto)} com saldo e sem custo médio` : 'Saldo físico × custo médio'} />
          <CartaoIndicador titulo="Produtos abaixo do mínimo" icon={AlertTriangle}
            valor={formatarQuantidade(estoque.abaixoMinimo)} detalhe="Produtos ativos · saldo disponível" />
        </section>

        <section className="panel" aria-label="Cobertura do inventário">
          <h2 className="panel__title"><ClipboardCheck size={18} aria-hidden="true" /> Cobertura do inventário</h2>
          <p className="field__hint">A acuracidade usa a última contagem aprovada de cada produto e compara a quantidade contada com o saldo anterior ao ajuste.</p>
          {estoque.produtos > 0 && <ProgressoIndicador parte={estoque.inventariados} total={estoque.produtos} rotulo="Cobertura do inventário" />}
          <div className="stat-grid dashboard-resumo-estoque">
            <CartaoIndicador titulo="Produtos inventariados" icon={ClipboardCheck} valor={formatarQuantidade(estoque.inventariados)} />
            <CartaoIndicador titulo="Produtos com divergência" icon={AlertTriangle}
              valor={formatarQuantidade(estoque.inventariados - estoque.semDivergencia)} />
            <CartaoIndicador titulo="Produtos sem contagem aprovada" icon={Package}
              valor={formatarQuantidade(estoque.produtos - estoque.inventariados)} />
          </div>
        </section>
      </>}
    </section>
  )
}