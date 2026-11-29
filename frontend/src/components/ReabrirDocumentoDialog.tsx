import { useId, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import type { LoginRequest } from '../api/authTypes'
import { ApiError } from '../api/client'
import { Button } from './Button'
import { FieldError } from './FieldError'
import { Modal } from './Modal'

interface ReabrirDocumentoDialogProps {
  title: string
  consequence: string
  onClose: () => void
  onAuthorize: (credentials: LoginRequest) => Promise<void>
}

export function ReabrirDocumentoDialog({ title, consequence, onClose, onAuthorize }: ReabrirDocumentoDialogProps) {
  const id = useId()
  const submitting = useRef(false)
  const [pending, setPending] = useState(false)
  const [error, setError] = useState<string>()

  function close() {
    if (!submitting.current) onClose()
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (submitting.current) return
    const form = event.currentTarget
    const data = new FormData(form)
    const login = String(data.get('login') ?? '').trim()
    const senha = String(data.get('senha') ?? '')
    const passwordInput = form.elements.namedItem('senha') as HTMLInputElement
    passwordInput.value = ''
    if (!login || !senha) {
      setError('Informe o usuário e a senha do supervisor.')
      return
    }
    submitting.current = true
    setPending(true)
    setError(undefined)
    try {
      await onAuthorize({ login, senha })
      onClose()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Não foi possível reabrir. Tente novamente.')
      submitting.current = false
      setPending(false)
    }
  }

  return (
    <Modal open title={title} onClose={close} footer={
      <>
        <Button variant="secondary" onClick={close} disabled={pending}>Cancelar</Button>
        <Button type="submit" form={id} variant="primary" loading={pending}>Autorizar e reabrir</Button>
      </>
    }>
      <form id={id} className="form" onSubmit={submit} autoComplete="off">
        <p>{consequence}</p>
        <p>Um supervisor da unidade deve informar o próprio usuário e senha, mesmo que já esteja logado.</p>
        <label className="field">
          <span className="field__label">Usuário do supervisor</span>
          <input className="field__input" name="login" required autoComplete="off" disabled={pending} />
        </label>
        <label className="field">
          <span className="field__label">Senha do supervisor</span>
          <input className="field__input" name="senha" type="password" required autoComplete="off" disabled={pending} />
        </label>
        <FieldError message={error} />
      </form>
    </Modal>
  )
}
