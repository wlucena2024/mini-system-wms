import { useState } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { postCsv } from '../api/client'
import { useToast } from '../hooks/useToast'
import { Button } from './Button'
import { Modal } from './Modal'

const modelo = 'sku;nome;unidade;controla_lote;gtin;quantidade;endereco;lote;validade;custo_unitario\n'

interface Resultado {
  aplicado: boolean
  produtosNovos: number
  linhasDeSaldo: number
  unidades: number
  erros: { linha: number; mensagem: string }[]
}

export function CargaInicialDialog({ onClose }: { onClose: () => void }) {
  const [arquivo, setArquivo] = useState<File>()
  const [csvValidado, setCsvValidado] = useState<string>()
  const cache = useQueryClient()
  const { showToast } = useToast()
  const carga = useMutation({
    mutationFn: async (aplicar: boolean) => {
      if (!arquivo || arquivo.size > 1024 * 1024) throw new Error('Selecione um CSV de até 1 MB.')
      const csv = aplicar && csvValidado !== undefined ? csvValidado : await arquivo.text()
      const resultado = await postCsv<Resultado>('/produtos/carga-inicial', csv, { aplicar })
      setCsvValidado(!aplicar && resultado.erros.length === 0 ? csv : undefined)
      return resultado
    },
    onSuccess: (resultado) => {
      if (!resultado.aplicado) return
      for (const chave of ['produtos', 'enderecos', 'lotes', 'movimentacoes', 'dashboard', 'alertas']) {
        void cache.invalidateQueries({ queryKey: [chave] })
      }
      showToast(`Carga aplicada. ${resultado.produtosNovos} produtos novos e ${resultado.unidades} unidades.`, 'success')
      onClose()
    },
  })

  return <Modal open title="Carga inicial de produtos e estoque" onClose={() => { if (!carga.isPending) onClose() }} footer={
    <>
      <Button variant="secondary" onClick={onClose} disabled={carga.isPending}>Cancelar</Button>
      <Button variant="secondary" onClick={() => carga.mutate(false)} disabled={!arquivo || carga.isPending}>Validar CSV</Button>
      <Button onClick={() => carga.mutate(true)} disabled={csvValidado === undefined || carga.isPending}>Aplicar carga</Button>
    </>
  }>
    <p>Use CSV UTF-8 separado por ponto e vírgula, com até 2.000 linhas. Cadastre as unidades de medida e as posições antes da carga.</p>
    <p>Use uma linha por SKU, posição e lote. Para cadastrar apenas o produto, deixe quantidade e dados de saldo em branco. Use a validade no formato AAAA-MM-DD.</p>
    <p>Para SKUs cadastrados, a carga preserva o cadastro e só lança saldo em produtos sem histórico de movimentação.</p>
    <a className="btn btn--secondary" download="modelo-carga-inicial.csv" href={'data:text/csv;charset=utf-8,' + encodeURIComponent(modelo)}>
      Baixar modelo CSV
    </a>
    <label className="field">
      <span className="field__label">Arquivo CSV</span>
      <input type="file" className="field__input" accept=".csv,text/csv" disabled={carga.isPending} onChange={(evento) => {
        setArquivo(evento.target.files?.[0])
        setCsvValidado(undefined)
        carga.reset()
      }} />
    </label>
    {carga.isPending && <p role="status">Processando o arquivo…</p>}
    {carga.error && <p className="field-error" role="alert">{carga.error.message}</p>}
    {carga.data && <div aria-live="polite">
      <p>{carga.data.produtosNovos} produtos novos · {carga.data.linhasDeSaldo} linhas de saldo · {carga.data.unidades} unidades</p>
      {carga.data.erros.length > 0 && <ul>{carga.data.erros.map((erro, indice) => <li key={`${erro.linha}-${indice}`}>
        Linha {erro.linha} · {erro.mensagem}
      </li>)}</ul>}
      {csvValidado !== undefined && <p>Validação concluída. Confirme para registrar a carga.</p>}
    </div>}
  </Modal>
}
