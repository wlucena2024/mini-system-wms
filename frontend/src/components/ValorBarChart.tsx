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
import { formatarMoeda, formatarMoedaCompacta } from '../utils/moeda'
import { EmptyState } from './EmptyState'

export interface BarraValor {
    nome: string
    valor: number
    /** Cor do topo e da base do gradiente da barra. */
    de: string
    ate: string
}

interface BarraDados extends BarraValor {
    fill: string
}

interface TooltipItem {
    payload?: BarraDados
}

interface ChartTooltipProps {
    active?: boolean
    payload?: TooltipItem[]
}

function ChartTooltip({ active, payload }: ChartTooltipProps) {
    const barra = payload?.[0]?.payload
    if (!active || !barra) {
        return null
    }
    return (
        <div className="chart-tooltip">
            <span className="chart-tooltip__dot" style={{ backgroundColor: barra.ate }} />
            <span className="chart-tooltip__label">{barra.nome}</span>
            <strong className="chart-tooltip__value">{formatarMoeda(barra.valor)}</strong>
        </div>
    )
}

interface ValorBarChartProps {
    titulo: string
    /** Texto abaixo do titulo (ex.: total movimentado). */
    subtitulo?: string
    barras: BarraValor[]
    /** Prefixo unico para os ids dos gradientes SVG. */
    gradientId: string
    vazioMensagem?: string
}

export function ValorBarChart({
                                  titulo,
                                  subtitulo,
                                  barras,
                                  gradientId,
                                  vazioMensagem = 'Nenhum valor movimentado no periodo selecionado.',
                              }: ValorBarChartProps) {
    const total = barras.reduce((soma, barra) => soma + barra.valor, 0)
    const dados: BarraDados[] = barras.map((barra, indice) => ({
        ...barra,
        fill: `url(#${gradientId}-${indice})`,
    }))

    return (
        <article className="chart-card" aria-label={titulo}>
            <header className="chart-card__head">
                <h3 className="chart-card__title">{titulo}</h3>
                {subtitulo && <p className="chart-card__total">{subtitulo}</p>}
            </header>

            {total === 0 ? (
                <EmptyState title="Sem valores" message={vazioMensagem} />
            ) : (
                <ResponsiveContainer width="100%" height={280}>
                    <BarChart
                        data={dados}
                        margin={{ top: 28, right: 16, bottom: 4, left: 0 }}
                        barCategoryGap="32%"
                    >
                        <defs>
                            {dados.map((barra, indice) => (
                                <linearGradient
                                    key={barra.nome}
                                    id={`${gradientId}-${indice}`}
                                    x1="0"
                                    y1="0"
                                    x2="0"
                                    y2="1"
                                >
                                    <stop offset="0%" stopColor={barra.de} />
                                    <stop offset="100%" stopColor={barra.ate} />
                                </linearGradient>
                            ))}
                        </defs>

                        <CartesianGrid vertical={false} stroke="var(--color-border)" strokeDasharray="4 4" />
                        <XAxis
                            dataKey="nome"
                            tickLine={false}
                            axisLine={false}
                            tick={{ fill: 'var(--color-text-secondary)', fontSize: 13, fontWeight: 600 }}
                        />
                        <YAxis
                            tickLine={false}
                            axisLine={false}
                            width={56}
                            tick={{ fill: 'var(--color-text-secondary)', fontSize: 12 }}
                            tickFormatter={(valor: number) => formatarMoedaCompacta(valor)}
                        />
                        <Tooltip
                            cursor={{ fill: 'var(--color-primary-soft)' }}
                            content={<ChartTooltip />}
                        />
                        <Bar dataKey="valor" radius={[10, 10, 0, 0]} maxBarSize={80} animationDuration={700}>
                            {dados.map((barra) => (
                                <Cell key={barra.nome} fill={barra.fill} />
                            ))}
                            <LabelList
                                dataKey="valor"
                                position="top"
                                fill="var(--color-text)"
                                fontSize={13}
                                fontWeight={700}
                                formatter={(valor: unknown) => formatarMoeda(Number(valor))}
                            />
                        </Bar>
                    </BarChart>
                </ResponsiveContainer>
            )}
        </article>
    )
}
