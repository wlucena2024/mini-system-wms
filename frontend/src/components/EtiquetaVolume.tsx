import { useLayoutEffect, useRef } from 'react'
import { createPortal } from 'react-dom'
import { Printer } from 'lucide-react'
import { Button } from './Button'
import { Modal } from './Modal'
import '../styles/checkout.css'

// Símbolos Code 39 usados nas etiquetas operacionais.
const DIGITOS = [0x034, 0x121, 0x061, 0x160, 0x031, 0x130, 0x070, 0x025, 0x124, 0x064]
const LETRAS: Record<string, number> = { C: 0x148, E: 0x118, L: 0x043, V: 0x0c1 }
const DELIMITADOR = 0x094

function CodigoDeBarras({ codigo }: { codigo: string }) {
  const canvas = useRef<HTMLCanvasElement>(null)

  useLayoutEffect(() => {
    const elemento = canvas.current
    if (!elemento) return
    const simbolos = [DELIMITADOR, LETRAS[codigo[0]], ...Array.from(codigo.slice(1), (digito) => DIGITOS[Number(digito)]), DELIMITADOR]
    const modulo = 3
    const margem = 12 * modulo
    elemento.width = 2 * margem + (16 * simbolos.length - 1) * modulo
    elemento.height = 100
    const contexto = elemento.getContext('2d')
    if (!contexto) return
    contexto.fillStyle = '#fff'
    contexto.fillRect(0, 0, elemento.width, elemento.height)
    contexto.fillStyle = '#000'
    let x = margem
    for (const simbolo of simbolos) {
      for (let indice = 0; indice < 9; indice += 1) {
        const largura = (simbolo & (1 << (8 - indice)) ? 3 : 1) * modulo
        if (indice % 2 === 0) contexto.fillRect(x, 0, largura, elemento.height)
        x += largura
      }
      x += modulo
    }
  }, [codigo])

  return <canvas ref={canvas} className="checkout-etiqueta__codigo" role="img" aria-label={'Código ' + codigo} />
}

export function EtiquetaVolume({ pedido, codigo, onClose }: { pedido: string; codigo: string; onClose: () => void }) {
  return <EtiquetaImprimivel titulo="Etiqueta do volume" descricao={'Pedido ' + pedido} codigo={codigo} onClose={onClose} />
}

export function EtiquetaImprimivel({ titulo, descricao, detalhe, codigo, onClose }: {
  titulo: string; descricao: string; detalhe?: string; codigo: string; onClose: () => void
}) {
  const etiqueta = (
    <div className="checkout-etiqueta">
      <strong>{descricao}</strong>
      {detalhe && <span>{detalhe}</span>}
      <CodigoDeBarras codigo={codigo} />
      <strong>{codigo}</strong>
    </div>
  )
  return (
    <>
      <Modal open title={titulo} onClose={onClose} footer={
        <Button type="button" iconLeft={<Printer size={16} />} onClick={() => window.print()}>Imprimir etiqueta</Button>
      }>
        {etiqueta}
      </Modal>
      {createPortal(<div className="checkout-etiqueta-print" aria-hidden="true">{etiqueta}</div>, document.body)}
    </>
  )
}
