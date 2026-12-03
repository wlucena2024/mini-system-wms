import { useCallback, useRef } from 'react'

export function useEnvioRascunho() {
  const chaves = useRef(new Map<string, string>())
  const reiniciar = useCallback(() => chaves.current.clear(), [])

  function chavePara(dados: unknown) {
    const corpo = JSON.stringify(dados)
    const existente = chaves.current.get(corpo)
    if (existente) return existente
    const chave = crypto.randomUUID()
    chaves.current.set(corpo, chave)
    return chave
  }

  return { chavePara, reiniciar }
}
