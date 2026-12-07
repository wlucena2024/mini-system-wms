import { createContext, useContext, useEffect, useLayoutEffect, useState } from 'react'
import type { ReactNode } from 'react'

const CHAVE_TEMA = 'pontewms.tema'
const TemaContext = createContext<{ escuro: boolean; alternar: () => void } | null>(null)

export function TemaProvider({ children }: { children: ReactNode }) {
  const [escuro, setEscuro] = useState(() => {
    try {
      return window.localStorage.getItem(CHAVE_TEMA) === 'escuro'
    } catch {
      return false
    }
  })

  useLayoutEffect(() => {
    document.documentElement.dataset.tema = escuro ? 'escuro' : 'claro'
  }, [escuro])

  useEffect(() => {
    function atualizarEmOutraAba(evento: StorageEvent) {
      if (evento.key === CHAVE_TEMA || evento.key === null) setEscuro(evento.newValue === 'escuro')
    }

    window.addEventListener('storage', atualizarEmOutraAba)
    return () => window.removeEventListener('storage', atualizarEmOutraAba)
  }, [])

  function alternar() {
    const novo = !escuro
    setEscuro(novo)
    try {
      window.localStorage.setItem(CHAVE_TEMA, novo ? 'escuro' : 'claro')
    } catch {
      // A troca continua disponível durante a sessão com o armazenamento desabilitado.
    }
  }

  return <TemaContext.Provider value={{ escuro, alternar }}>{children}</TemaContext.Provider>
}

export function useTema() {
  const tema = useContext(TemaContext)
  if (!tema) throw new Error('useTema requer TemaProvider.')
  return tema
}
