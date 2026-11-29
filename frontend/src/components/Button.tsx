import { Loader2 } from 'lucide-react'
import { forwardRef } from 'react'
import type { ButtonHTMLAttributes, ReactNode } from 'react'

type ButtonVariant = 'primary' | 'secondary' | 'ghost' | 'danger'
type ButtonSize = 'sm' | 'md' | 'lg'

export interface ButtonProps
  extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: ButtonVariant
  size?: ButtonSize
  /** Troca o ícone por um spinner, mantém o texto e desabilita o botão. */
  loading?: boolean
  iconLeft?: ReactNode
  iconRight?: ReactNode
}

/**
 * Botão reutilizável tipado. Variantes primary/secondary/ghost/danger,
 * tamanhos sm/md/lg (default md) e estado loading.
 */
export const Button = forwardRef<HTMLButtonElement, ButtonProps>(
  function Button(
    {
      variant = 'primary',
      size = 'md',
      loading = false,
      iconLeft,
      iconRight,
      disabled,
      type = 'button',
      className,
      children,
      ...rest
    },
    ref,
  ) {
    const classes = [
      'btn',
      `btn--${variant}`,
      `btn--${size}`,
      className,
    ]
      .filter(Boolean)
      .join(' ')

    const leading = loading ? (
      <Loader2 className="btn__spinner" size={16} aria-hidden="true" />
    ) : (
      iconLeft
    )

    return (
      <button
        ref={ref}
        type={type}
        className={classes}
        disabled={disabled || loading}
        aria-busy={loading || undefined}
        {...rest}
      >
        {leading}
        {children}
        {!loading && iconRight}
      </button>
    )
  },
)
