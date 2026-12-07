import {
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  LabelList,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'
import { EmptyState } from './EmptyState'

// Azul-marinho para pedidos físicos e laranja para pedidos virtuais.
const FISICO = { de: 'var(--color-chart-navy-light)', ate: 'var(--color-chart-navy)' }
const VIRTUAL = { de: 'var(--color-chart-orange-light)', ate: 'var(--color-accent)' }

interface BarraDados {
  nome: string
  valor: number
  fill: string
  solido: string
}

interface TooltipItem {
  payload?: BarraDados
}

interface ChartTooltipProps {
  active?: boolean
  payload?: TooltipItem[]
  unidade: string
}

function ChartTooltip({ active, payload, unidade }: ChartTooltipProps) {
  const barra = payload?.[0]?.payload
  if (!active || !barra) {
    return null
  }
  return (
    <div className="chart-tooltip">
      <span className="chart-tooltip__dot" style={{ backgroundColor: barra.solido }} />
      <span className="chart-tooltip__label">{barra.nome}</span>
      <strong className="chart-tooltip__value">
        {barra.valor.toLocaleString('pt-BR')} {unidade}
      </strong>
    </div>
  )
}

interface PedidosBarChartProps {
  titulo: string
  /** Texto exibido ao lado do valor no tooltip e no total (ex.: "pedidos"). */
  unidade: string
  fisico: number
  virtual: number
  /** Prefixo único para os ids dos gradientes SVG (evita colisão entre gráficos). */
  gradientId: string
}

/** Gráfico de barras de pedidos físicos e virtuais. */
export function PedidosBarChart({
  titulo,
  unidade,
  fisico,
  virtual,
  gradientId,
}: PedidosBarChartProps) {
  const total = fisico + virtual
  const idFisico = `${gradientId}-fisico`
  const idVirtual = `${gradientId}-virtual`

  const dados: BarraDados[] = [
    { nome: 'Físico', valor: fisico, fill: `url(#${idFisico})`, solido: FISICO.ate },
    { nome: 'Virtual', valor: virtual, fill: `url(#${idVirtual})`, solido: VIRTUAL.ate },
  ]

  return (
    <article
      className="chart-card"
      aria-label={`${titulo}: ${fisico} físico e ${virtual} virtual`}
    >
      <header className="chart-card__head">
        <h3 className="chart-card__title">{titulo}</h3>
        <p className="chart-card__total">
          <strong>{total.toLocaleString('pt-BR')}</strong> {unidade} no período
        </p>
      </header>

      {total === 0 ? (
        <EmptyState title="Sem dados" message="Nenhum pedido efetivo no período selecionado." />
      ) : (
        <ResponsiveContainer width="100%" height={260}>
          <BarChart data={dados} margin={{ top: 28, right: 16, bottom: 4, left: 0 }} barCategoryGap="32%">
            <defs>
              <linearGradient id={idFisico} x1="0" y1="0" x2="0" y2="1">
                <stop offset="0%" stopColor={FISICO.de} />
                <stop offset="100%" stopColor={FISICO.ate} />
              </linearGradient>
              <linearGradient id={idVirtual} x1="0" y1="0" x2="0" y2="1">
                <stop offset="0%" stopColor={VIRTUAL.de} />
                <stop offset="100%" stopColor={VIRTUAL.ate} />
              </linearGradient>
            </defs>

            <CartesianGrid vertical={false} stroke="var(--color-border)" strokeDasharray="4 4" />
            <XAxis
              dataKey="nome"
              tickLine={false}
              axisLine={false}
              tick={{ fill: 'var(--color-text-secondary)', fontSize: 13, fontWeight: 600 }}
            />
            <YAxis
              allowDecimals={false}
              tickLine={false}
              axisLine={false}
              width={40}
              tick={{ fill: 'var(--color-text-secondary)', fontSize: 12 }}
            />
            <Tooltip
              cursor={{ fill: 'var(--color-primary-soft)' }}
              content={<ChartTooltip unidade={unidade} />}
            />
            <Bar dataKey="valor" radius={[10, 10, 0, 0]} maxBarSize={72} animationDuration={700}>
              {dados.map((barra) => (
                <Cell key={barra.nome} fill={barra.fill} />
              ))}
              <LabelList dataKey="valor" position="top" fill="var(--color-text)" fontSize={14} fontWeight={700} />
            </Bar>
          </BarChart>
        </ResponsiveContainer>
      )}
    </article>
  )
}
