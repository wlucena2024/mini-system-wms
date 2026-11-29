interface FieldErrorProps {
  message?: string
  id?: string
}

/** Exibe a mensagem de erro (violation) de um campo, se houver. */
export function FieldError({ message, id }: FieldErrorProps) {
  if (!message) {
    return null
  }
  return (
    <span className="field-error" id={id} role="alert">
      {message}
    </span>
  )
}
