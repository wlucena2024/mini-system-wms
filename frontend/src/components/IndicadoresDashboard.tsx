import type { LucideIcon } from 'lucide-react'
import type { ReactNode } from 'react'
import '../styles/dashboard-indicadores.css'

const inteiro = new Intl.NumberFormat('pt-BR')

export function formatarQuantidade(valor: number) {
  return inteiro.format(valor)
}

export function CartaoIndicador({ titulo, valor, icon: Icon, detalhe }: {
  titulo: string
  valor: ReactNode
  icon: LucideIcon
  detalhe?: string
}) {
  return (
    <div className="stat-card">
      <span className="stat-card__icon"><Icon size={16} aria-hidden="true" /></span>
      <span className="stat-card__label">{titulo}</span>
      <span className="stat-card__value">{valor}</span>
      {detalhe && <span className="stat-card__hint">{detalhe}</span>}
    </div>
  )
}

export function ProgressoIndicador({ parte, total, rotulo }: { parte: number; total: number; rotulo: string }) {
  const percentual = total > 0 ? Math.floor(Math.min(parte / total, 1) * 100) : 0
  return (
    <div className="indicador-progresso">
      <div className="indicador-progresso__legenda">
        <span>{formatarQuantidade(parte)} / {formatarQuantidade(total)}</span>
        <strong>{percentual}%</strong>
      </div>
      <progress aria-label={rotulo} value={percentual} max={100} />
    </div>
  )
}