import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { faturarExpedicao } from '../api/expedicoes'
import type { ExpedicaoResponse } from '../api/types'
import { invalidarExpedicoes } from '../hooks/useExpedicoes'
import { useToast } from '../hooks/useToast'
import { Button } from './Button'
import { Modal } from './Modal'

export function FaturamentoExpedicaoDialog({ expedicao, onClose }: { expedicao: ExpedicaoResponse; onClose: () => void }) {
  const cache = useQueryClient()
  const { showToast } = useToast()
  const [numero, setNumero] = useState('')
  const [serie, setSerie] = useState('')
  const [chaveAcesso, setChaveAcesso] = useState('')
  const faturar = useMutation({
    mutationFn: () => faturarExpedicao(expedicao.id, { numero, serie, chaveAcesso }),
    onSuccess: () => {
      invalidarExpedicoes(cache)
      showToast('NF-e vinculada à expedição.', 'success')
      onClose()
    },
  })
  const nota = expedicao.faturamento
  return <Modal open title={nota ? 'NF-e da expedição' : 'Registrar NF-e'} onClose={() => { if (!faturar.isPending) onClose() }}
    footer={nota ? <Button onClick={onClose}>Fechar</Button> : <>
      <Button variant="secondary" onClick={onClose} disabled={faturar.isPending}>Voltar</Button>
      <Button type="submit" form="faturamento-expedicao" loading={faturar.isPending}>Registrar NF-e</Button>
    </>}>
    <form id="faturamento-expedicao" className="form" onSubmit={(e) => { e.preventDefault(); if (!nota) faturar.mutate() }}>
      <p>Pedido <strong>{expedicao.pedidoNumero}</strong></p>
      {!nota && <p className="field__hint">Informe os dados da NF-e emitida no sistema fiscal.</p>}
      <label className="field"><span className="field__label">Número da NF-e</span>
        <input className="field__input" inputMode="numeric" required pattern="[0-9]{1,9}" maxLength={9}
          readOnly={!!nota} value={nota?.numero ?? numero} onChange={(e) => setNumero(e.target.value)} />
      </label>
      <label className="field"><span className="field__label">Série</span>
        <input className="field__input" inputMode="numeric" required pattern="[0-9]{1,3}" maxLength={3}
          readOnly={!!nota} value={nota?.serie ?? serie} onChange={(e) => setSerie(e.target.value)} />
      </label>
      <label className="field"><span className="field__label">Chave de acesso</span>
        <input className="field__input" inputMode="numeric" required pattern="[0-9]{44}" maxLength={44}
          readOnly={!!nota} value={nota?.chaveAcesso ?? chaveAcesso} onChange={(e) => setChaveAcesso(e.target.value.replace(/\D/g, ''))} />
      </label>
      {nota && <p className="field__hint">Registrada em {new Date(nota.registradoEm).toLocaleString('pt-BR')}</p>}
      {faturar.error && <p role="alert" className="state--error">{faturar.error.message}</p>}
    </form>
  </Modal>
}
