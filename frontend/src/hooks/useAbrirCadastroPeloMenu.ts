import { useEffect } from 'react'
import { useSearchParams } from 'react-router-dom'

export function useAbrirCadastroPeloMenu(abrir: () => void, habilitado = true) {
  const [params, setParams] = useSearchParams()
  useEffect(() => {
    if (!habilitado || params.get('novo') !== '1') return
    abrir()
    const proximos = new URLSearchParams(params)
    proximos.delete('novo')
    setParams(proximos, { replace: true })
  }, [abrir, habilitado, params, setParams])
}
