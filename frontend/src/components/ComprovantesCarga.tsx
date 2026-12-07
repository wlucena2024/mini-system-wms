import { useState } from 'react'
import { useMutation } from '@tanstack/react-query'
import { baixarComprovante, put } from '../api/client'
import { Button } from './Button'

export interface Comprovante {
  pedidoId: number
  cargaId: number
  recebidoPor: string
  recebidoEm: string
}

function base64(arquivo: File) {
  return new Promise<string>((resolve, reject) => {
    const leitor = new FileReader()
    leitor.onload = () => resolve(String(leitor.result).split(',')[1])
    leitor.onerror = () => reject(new Error('Não foi possível ler o anexo.'))
    leitor.readAsDataURL(arquivo)
  })
}

export function ComprovantesCarga({ cargaId, pedidos, comprovantes, atualizar }: {
  cargaId: number
  pedidos: { pedidoId: number; pedido: string }[]
  comprovantes: Comprovante[]
  atualizar: () => void
}) {
  const [selecionado, setSelecionado] = useState<number | null>(null)
  const salvar = useMutation({
    mutationFn: async ({ pedido, recebidoPor, recebidoEm, anexo }: {
      pedido: number; recebidoPor: string; recebidoEm: string; anexo: File
    }) => {
      if (anexo.size === 0 || anexo.size > 4 * 1024 * 1024) throw new Error('Escolha um arquivo de até 4 MB.')
      return put<Comprovante>(`/cargas/${cargaId}/comprovantes/${pedido}`,
        { recebidoPor, recebidoEm: recebidoEm || null, anexo: await base64(anexo) })
    },
    onSuccess: () => { setSelecionado(null); atualizar() },
  })
  const baixar = useMutation({
    mutationFn: (pedido: number) => baixarComprovante(`/cargas/${cargaId}/comprovantes/${pedido}/arquivo`),
  })
  return <section className="form">
    <h3>Comprovantes de entrega</h3>
    {pedidos.map(({ pedidoId, pedido }) => {
      const atual = comprovantes.find((item) => item.pedidoId === pedidoId)
      return <article key={pedidoId} className="panel">
        <p><strong>Pedido {pedido}</strong>{atual && ` · ${atual.recebidoPor} · ${new Date(atual.recebidoEm).toLocaleString('pt-BR')}`}</p>
        <div className="filters__actions">
          {atual && <Button size="sm" variant="secondary" onClick={() => baixar.mutate(pedidoId)}>Baixar comprovante</Button>}
          <Button size="sm" variant="secondary" onClick={() => {
            salvar.reset(); setSelecionado(selecionado === pedidoId ? null : pedidoId)
          }}>{atual ? 'Substituir comprovante' : 'Anexar comprovante'}</Button>
        </div>
        {selecionado === pedidoId && <form className="form" onSubmit={(e) => {
          e.preventDefault()
          const campos = new FormData(e.currentTarget)
          const anexo = campos.get('anexo')
          if (anexo instanceof File) salvar.mutate({
            pedido: pedidoId, recebidoPor: String(campos.get('recebidoPor')).trim(), recebidoEm: String(campos.get('recebidoEm')), anexo,
          })
        }}>
          <label className="field"><span className="field__label">Quem recebeu</span>
            <input className="field__input" name="recebidoPor" maxLength={120} defaultValue={atual?.recebidoPor} required />
          </label>
          <label className="field"><span className="field__label">Data e hora do recebimento</span>
            <input className="field__input" type="datetime-local" name="recebidoEm" defaultValue={atual?.recebidoEm.slice(0, 16)} />
            <small className="field__hint">Se ficar em branco, será usada a data da entrega registrada.</small>
          </label>
          <label className="field"><span className="field__label">Arquivo PDF, JPEG ou PNG</span>
            <input className="field__input" type="file" name="anexo" accept="application/pdf,image/jpeg,image/png" required />
          </label>
          <Button type="submit" loading={salvar.isPending}>Salvar comprovante</Button>
        </form>}
      </article>
    })}
    {(salvar.error || baixar.error) && <p role="alert" className="field-error">{(salvar.error ?? baixar.error)?.message}</p>}
  </section>
}
