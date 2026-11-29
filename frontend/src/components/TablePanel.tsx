import { useId } from 'react'
import type { ReactNode } from 'react'

interface TablePanelProps {
  title: string
  count: number
  children: ReactNode
}

export function TablePanel({ title, count, children }: TablePanelProps) {
  const titleId = useId()
  return (
    <section className="record-panel" aria-labelledby={titleId}>
      <header className="record-panel__header">
        <h2 id={titleId}>{title}</h2>
        <span className="record-panel__count">{count} {count === 1 ? 'registro' : 'registros'}</span>
      </header>
      <div className="table-wrapper record-panel__scroll" role="region" aria-labelledby={titleId} tabIndex={0}>
        {children}
      </div>
    </section>
  )
}
