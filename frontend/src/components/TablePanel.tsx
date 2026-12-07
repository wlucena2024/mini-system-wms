import { List, MoveHorizontal } from 'lucide-react'
import { useEffect, useId, useRef, useState } from 'react'
import type { ReactNode } from 'react'

interface TablePanelProps {
  title: string
  count: number
  children: ReactNode
}

export function RecordPanelHeader({ title, titleId, children }: { title: string; titleId: string; children?: ReactNode }) {
  return (
    <header className="record-panel__header">
      <div className="record-panel__heading">
        <span className="record-panel__icon" aria-hidden="true"><List size={18} /></span>
        <h2 id={titleId}>{title}</h2>
      </div>
      {children}
    </header>
  )
}

export function TablePanel({ title, count, children }: TablePanelProps) {
  const titleId = useId()
  const hintId = useId()
  const scroll = useRef<HTMLDivElement>(null)
  const [temRolagem, setTemRolagem] = useState(false)

  useEffect(() => {
    const area = scroll.current
    const tabela = area?.querySelector('table')
    if (!area || !tabela) {
      setTemRolagem(false)
      return
    }

    const medir = () => setTemRolagem(area.scrollWidth - area.clientWidth > 1)
    medir()
    const observador = new ResizeObserver(medir)
    observador.observe(area)
    observador.observe(tabela)
    return () => observador.disconnect()
  }, [children])

  return (
    <section className="record-panel" aria-labelledby={titleId}>
      <RecordPanelHeader title={title} titleId={titleId}>
        <span className="record-panel__count">{count} {count === 1 ? 'registro' : 'registros'}</span>
      </RecordPanelHeader>
      {temRolagem && <p className="record-panel__hint" id={hintId}>
        <MoveHorizontal size={15} aria-hidden="true" /> Role na horizontal para ver mais colunas
      </p>}
      <div ref={scroll} className="table-wrapper record-panel__scroll" role="region" aria-labelledby={titleId}
        aria-describedby={temRolagem ? hintId : undefined} tabIndex={temRolagem ? 0 : undefined}>
        {children}
      </div>
    </section>
  )
}
