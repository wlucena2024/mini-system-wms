import { useState } from 'react'
import type { FormEvent } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { post } from '../api/client'
import type { RecebimentoResponse } from '../api/types'
import { Button } from './Button'
import { Modal } from './Modal'

export function RecebimentoDivergenciaDialog({ nota, onClose }: {
  nota: RecebimentoResponse
  onClose: () => void
}) {
  const cache = useQueryClient()
  const excecaoSemNota = nota.conferenciaObrigatoria === true && !nota.notaFiscal
  const [motivo, setMotivo] = useState('')
  const [quantidades, setQuantidades] = useState<Record<number, string>>(() =>
    Object.fromEntries(nota.itens.map((item) => [item.id, String(item.quantidadeConferida)])))
  const salvar = useMutation({
    mutationFn: () => post('/recebimentos/' + nota.id + '/confirmar-divergencia', {
      motivo,
      quantidades: Object.fromEntries(Object.entries(quantidades).map(([id, quantidade]) => [id, Number(quantidade)])),
    }),
    onSuccess: () => {
      void cache.invalidateQueries()
      onClose()
    },
  })
  function confirmar(evento: FormEvent) {
    evento.preventDefault()
    salvar.mutate()
  }

  return (
    <Modal open title={excecaoSemNota ? 'Autorizar recebimento sem nota fiscal' : 'Confirmar recebimento com divergência'} size="wide" onClose={onClose}
      footer={<>
        <Button type="button" variant="secondary" onClick={onClose}>Voltar</Button>
        <Button type="submit" form="divergencia-recebimento" loading={salvar.isPending}>Confirmar estoque</Button>
      </>}>
      <form id="divergencia-recebimento" className="form" onSubmit={confirmar}>
        <p>{excecaoSemNota
          ? 'Informe a quantidade física e o motivo da entrada sem nota fiscal.'
          : 'Informe a quantidade física em condição de entrar no estoque. Descreva faltas, sobras ou avarias no motivo.'}</p>
        {nota.itens.map((item) => (
          <label key={item.id} className="field">
            <span className="field__label">{item.produtoCodigo} — {item.produtoNome} · Previsto {item.quantidade} {item.unidadeSigla}</span>
            <input required className="field__input" type="number" min={0} max={2147483647}
              value={quantidades[item.id]}
              onChange={(evento) => {
                const quantidade = evento.target.value
                setQuantidades((atual) => ({ ...atual, [item.id]: quantidade }))
              }} />
            {quantidades[item.id] !== '' && (
              <span className="field__hint">
                Diferença em relação ao previsto {Number(quantidades[item.id]) - item.quantidade} {item.unidadeSigla}
              </span>
            )}
          </label>
        ))}
        <label className="field">
          <span className="field__label">Motivo</span>
          <textarea required className="field__input" maxLength={160} value={motivo}
            onChange={(evento) => setMotivo(evento.target.value)} />
        </label>
        {salvar.error && <p role="alert" className="state--error">{salvar.error.message}</p>}
      </form>
    </Modal>
  )
}
