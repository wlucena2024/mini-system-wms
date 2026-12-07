import { useState } from 'react'
import { useMutation, useQuery } from '@tanstack/react-query'
import { estadoAcessoPortal, gerarAcessoPortal, revogarAcessoPortal } from '../api/portalCliente'
import { Button } from './Button'
import { Modal } from './Modal'

export function AcessoPortalCliente({ cliente, fechar }: { cliente: { id: number; nome: string }; fechar: () => void }) {
  const [link, setLink] = useState('')
  const [copiado, setCopiado] = useState(false)
  const acesso = useQuery({ queryKey: ['portal-acesso', cliente.id], queryFn: () => estadoAcessoPortal(cliente.id) })
  const gerar = useMutation({
    mutationFn: () => gerarAcessoPortal(cliente.id),
    onSuccess: (dados) => {
      setLink(new URL(dados.caminho, window.location.origin).href)
      setCopiado(false)
      void acesso.refetch()
    },
  })
  const revogar = useMutation({
    mutationFn: () => revogarAcessoPortal(cliente.id),
    onSuccess: () => { setLink(''); setCopiado(false); void acesso.refetch() },
  })
  const erro = acesso.error ?? gerar.error ?? revogar.error
  return <Modal open title="Acesso ao portal do cliente" onClose={fechar}>
    <div className="form">
      <p><strong>{cliente.nome}</strong> pode acompanhar os pedidos vinculados a este cadastro. O link vale por 30 dias.</p>
      {acesso.isPending && <p role="status">Consultando acesso…</p>}
      {acesso.data?.expiraEm && <p>Acesso ativo até {new Date(acesso.data.expiraEm).toLocaleDateString('pt-BR')}.</p>}
      {link && <div className="form">
        <label className="field"><span className="field__label">Link para enviar ao cliente</span>
          <input className="field__input" value={link} readOnly onFocus={(e) => e.target.select()} />
        </label>
        <Button variant="secondary" onClick={() => {
          void navigator.clipboard?.writeText(link).then(() => setCopiado(true)).catch(() => setCopiado(false))
        }}>{copiado ? 'Link copiado' : 'Copiar link'}</Button>
      </div>}
      {erro && <p role="alert" className="field-error">{erro.message}</p>}
      <div className="filters__actions">
        <Button loading={gerar.isPending} disabled={revogar.isPending} onClick={() => gerar.mutate()}>
          {acesso.data?.expiraEm ? 'Substituir link ativo' : 'Gerar link de acesso'}
        </Button>
        {acesso.data?.expiraEm && <Button variant="secondary" loading={revogar.isPending} disabled={gerar.isPending}
          onClick={() => revogar.mutate()}>Revogar acesso</Button>}
      </div>
    </div>
  </Modal>
}
