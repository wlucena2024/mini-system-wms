import type { LucideIcon } from 'lucide-react'
import type { ReactNode } from 'react'

interface PageHeaderProps {
  title: string
  icon: LucideIcon
  description?: string
  highlight?: boolean
  children?: ReactNode
}

export function PageHeader({ title, icon: Icon, description, highlight, children }: PageHeaderProps) {
  return (
    <header className={`page__header${highlight ? ' page__header--overview' : ''}`}>
      <div className="page__heading">
        <span className="page__icon" aria-hidden="true"><Icon size={24} strokeWidth={1.8} /></span>
        <div>
          <h1 className="page__title">{title}</h1>
          {description && <p className="page__description">{description}</p>}
        </div>
      </div>
      {children != null && <div className="page__header-actions">{children}</div>}
    </header>
  )
}
