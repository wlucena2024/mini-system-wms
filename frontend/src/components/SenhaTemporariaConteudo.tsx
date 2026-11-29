import { Copy } from 'lucide-react'
import { useId } from 'react'
import type { SenhaTemporariaResponse } from '../api/authTypes'
import { useToast } from '../hooks/useToast'
import { Button } from './Button'

export function SenhaTemporariaConteudo({ resultado }: { resultado: SenhaTemporariaResponse }) {
  const id = useId()
  const { showToast } = useToast()

  async function copiar() {
    try {
      await navigator.clipboard.writeText(resultado.senhaTemporaria)
      showToast('Senha temporária copiada.', 'success')
    } catch {
      showToast('Selecione e copie a senha no campo.', 'error')
    }
  }

  return (
    <div className="form">
      <p>Compartilhe a senha em particular com <strong>{resultado.login}</strong>. Ela é exibida somente agora.</p>
      <div className="field">
        <label className="field__label" htmlFor={id}>Senha temporária</label>
        <div className="admin-temporary-password">
          <input id={id} className="field__input" value={resultado.senhaTemporaria} readOnly spellCheck={false} />
          <Button variant="secondary" iconLeft={<Copy size={16} aria-hidden="true" />} onClick={copiar}>Copiar</Button>
        </div>
      </div>
    </div>
  )
}
