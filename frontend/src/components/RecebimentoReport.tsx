import { Printer } from 'lucide-react'
import { createPortal } from 'react-dom'
import type { RecebimentoResponse } from '../api/types'
import { useAuth } from '../auth/AuthContext'
import { formatarCustoUnitario, formatarMoeda } from '../utils/moeda'
import { formatarDataIso } from '../utils/semana'
import { Button } from './Button'
import { Modal } from './Modal'

interface RecebimentoReportProps {
  recebimento: RecebimentoResponse
  onClose: () => void
}

export function RecebimentoReport({ recebimento, onClose }: RecebimentoReportProps) {
  const { usuario } = useAuth()
  const title = `Relatório do recebimento #${recebimento.id}`
  const totalUnidades = recebimento.itens.reduce((total, item) => total + (item.quantidadeRecebida ?? item.quantidade), 0)
  const content = (
    <>
      <dl className="recebimento-report__details">
        <div><dt>Unidade</dt><dd>{usuario?.armazemNome ?? '—'}</dd></div>
        <div><dt>Fornecedor</dt><dd>{recebimento.fornecedor || '—'}</dd></div>
        <div><dt>Nota fiscal</dt><dd>{recebimento.notaFiscal || '—'}</dd></div>
        <div><dt>Data do recebimento</dt><dd>{formatarDataIso(recebimento.data)}</dd></div>
        <div><dt>Situação</dt><dd>Confirmado</dd></div>
      </dl>
      {recebimento.motivoDivergencia && (
        <p>{recebimento.motivoDivergencia} · Aprovada por {recebimento.divergenciaAprovadaPor}</p>
      )}
      <div className="table-wrapper">
        <table className="table">
          <thead>
            <tr>
              <th scope="col">Código</th>
              <th scope="col">Produto</th>
              <th scope="col" className="table__num">Previsto</th>
              <th scope="col" className="table__num">Recebido</th>
              <th scope="col" className="table__num">Diferença</th>
              <th scope="col" className="table__num">Custo unitário da nota</th>
              <th scope="col" className="table__num">Subtotal</th>
            </tr>
          </thead>
          <tbody>
            {recebimento.itens.map((item) => (
              <tr key={item.id}>
                <td>{item.produtoCodigo}</td>
                <td>{item.produtoNome}
                  {item.codigoLote && <span className="cell-sub">
                    Lote {item.codigoLote} · validade {item.validade?.split('-').reverse().join('/')}
                  </span>}
                </td>
                <td className="table__num">{item.quantidade} {item.unidadeSigla}</td>
                <td className="table__num">{item.quantidadeRecebida ?? item.quantidade} {item.unidadeSigla}</td>
                <td className="table__num">{(item.quantidadeRecebida ?? item.quantidade) - item.quantidade}</td>
                <td className="table__num">{formatarCustoUnitario(item.custoUnitario)}</td>
                <td className="table__num">{formatarMoeda(item.valorTotal)}</td>
              </tr>
            ))}
          </tbody>
          <tfoot>
            <tr>
              <th scope="row" colSpan={3}>Total</th>
              <td className="table__num">{totalUnidades}</td>
              <td />
              <td />
              <td className="table__num">{formatarMoeda(recebimento.valorTotal)}</td>
            </tr>
          </tfoot>
        </table>
      </div>
    </>
  )

  return (
    <>
      <Modal open title={title} size="wide" onClose={onClose} footer={
        <>
          <Button variant="secondary" onClick={onClose}>Fechar</Button>
          <Button variant="primary" onClick={() => window.print()} iconLeft={<Printer size={16} aria-hidden="true" />}>
            Imprimir ou salvar PDF
          </Button>
        </>
      }>
        {content}
      </Modal>
      {createPortal(
        <article className="recebimento-report-print">
          <h1>{title}</h1>
          {content}
        </article>,
        document.body,
      )}
    </>
  )
}
