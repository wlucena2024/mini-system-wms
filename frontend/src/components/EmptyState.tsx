import { Inbox } from 'lucide-react'
import type { ReactNode } from 'react'

interface EmptyStateProps {
  title?: string
  message?: string
  action?: ReactNode
}

export function EmptyState({
  title = 'Nada por aqui',
  message = 'Nenhum registro encontrado.',
  action,
}: EmptyStateProps) {
  return (
    <div className="state state--empty">
      <Inbox className="state__icon" size={32} aria-hidden="true" />
      <p className="state__title">{title}</p>
      <p className="state__message">{message}</p>
      {action}
    </div>
  )
}
