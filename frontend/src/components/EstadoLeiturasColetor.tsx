import { useEffect, useState } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { descartarLeituraRejeitada, estadoLeituras, EVENTO_LEITURA_COLETOR, reenviarLeitura } from '../api/leiturasColetor'
import { Button } from './Button'

export function EstadoLeiturasColetor() {
  const cache = useQueryClient()
  const [estado, setEstado] = useState(estadoLeituras)
  const [online, setOnline] = useState(navigator.onLine)
  const [enviando, setEnviando] = useState(false)

  useEffect(() => {
    const atualizar = () => { setEstado(estadoLeituras()); setOnline(navigator.onLine) }
    async function reconectar() {
      atualizar()
      try {
        if (navigator.onLine && await reenviarLeitura()) void cache.invalidateQueries()
      } catch {
        atualizar()
      }
    }
    window.addEventListener(EVENTO_LEITURA_COLETOR, atualizar)
    window.addEventListener('storage', atualizar)
    window.addEventListener('online', reconectar)
    window.addEventListener('offline', atualizar)
    void reconectar()
    return () => {
      window.removeEventListener(EVENTO_LEITURA_COLETOR, atualizar)
      window.removeEventListener('storage', atualizar)
      window.removeEventListener('online', reconectar)
      window.removeEventListener('offline', atualizar)
    }
  }, [cache])

  async function resolver() {
    setEnviando(true)
    try {
      if (estado.pendente?.erro) await descartarLeituraRejeitada()
      else if (await reenviarLeitura()) await cache.invalidateQueries()
    } catch {
      setEstado(estadoLeituras())
    } finally {
      setEnviando(false)
    }
  }

  if (online && !estado.pendente && !estado.confirmada) return null
  return <div className="panel" aria-live="polite">
    {!online && <p>Coletor sem conexão.</p>}
    {estado.pendente && <>
      <p><strong>{estado.pendente.erro ? 'Leitura rejeitada' : 'Leitura pendente'}</strong> · {estado.pendente.rotulo}</p>
      {estado.pendente.erro && <p className="field-error">{estado.pendente.erro}</p>}
      <Button variant="secondary" onClick={() => void resolver()}
        disabled={enviando || (!online && !estado.pendente.erro)}>
        {estado.pendente.erro ? 'Limpar leitura rejeitada' : 'Reenviar leitura'}
      </Button>
    </>}
    {estado.confirmada && <p className="field__hint">Última leitura confirmada · {estado.confirmada}</p>}
  </div>
}
