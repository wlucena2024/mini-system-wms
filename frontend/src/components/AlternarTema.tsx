import { Moon, Sun } from 'lucide-react'
import { useTema } from './TemaProvider'

export function AlternarTema() {
  const { escuro, alternar } = useTema()
  const Icone = escuro ? Sun : Moon
  return (
    <button type="button" className="tema-toggle" aria-label="Tema escuro" aria-pressed={escuro}
      title={escuro ? 'Desativar tema escuro' : 'Ativar tema escuro'} onClick={alternar}>
      <Icone size={19} aria-hidden="true" />
    </button>
  )
}
