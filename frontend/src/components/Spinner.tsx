import { Loader2 } from 'lucide-react'

interface SpinnerProps {
  label?: string
}

export function Spinner({ label = 'Carregando...' }: SpinnerProps) {
  return (
    <div className="spinner" role="status" aria-live="polite">
      <Loader2 className="spinner__icon" size={24} aria-hidden="true" />
      <span className="spinner__label">{label}</span>
    </div>
  )
}
