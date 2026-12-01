import type { PedidoResponse } from '../api/types'
import { formatarMoeda } from '../utils/moeda'
import { formatarDataIso } from '../utils/semana'
import { Button } from './Button'
import { Modal } from './Modal'
import { StatusBadge } from './StatusBadge'
import { TablePanel } from './TablePanel'

export function ConsultaPedidoDialog({ pedido, onClose }: { pedido: PedidoResponse; onClose: () => void }) {
  return (
    <Modal open size="wide" title={`Pedido ${pedido.numero}`} onClose={onClose}
        footer={<Button variant="secondary" onClick={onClose}>Fechar</Button>}>
      <dl className="pedido-consulta__dados">
        <div><dt>Cliente</dt><dd>{pedido.cliente || '—'}</dd></div>
        <div><dt>Data</dt><dd>{formatarDataIso(pedido.data)}</dd></div>
        <div><dt>Status</dt><dd><StatusBadge status={pedido.statusOperacional ?? pedido.status} /></dd></div>
        <div><dt>Tipo</dt><dd>{pedido.tipo === 'FISICO' ? 'Físico' : 'Virtual'}</dd></div>
        <div><dt>Modo de baixa</dt><dd>{pedido.modoBaixa === 'RESERVA' ? 'Reserva' : 'Baixa direta'}</dd></div>
        {pedido.canalOperacional && <div><dt>Canal</dt><dd>{pedido.canalOperacional === 'BALCAO' ? 'Balcão' : 'Entrega'}</dd></div>}
        {pedido.confirmadoIntegracaoEm && <div><dt>Confirmado pela integração</dt><dd>{new Date(pedido.confirmadoIntegracaoEm).toLocaleString('pt-BR')}</dd></div>}
        {pedido.plataforma && <div><dt>Plataforma</dt><dd>{pedido.plataforma}</dd></div>}
        {pedido.numeroExterno && <div><dt>Número externo</dt><dd>{pedido.numeroExterno}</dd></div>}
      </dl>
      <TablePanel title="Itens do pedido" count={pedido.itens.length}>
        <table className="table">
          <thead>
            <tr>
              <th scope="col">Código do produto</th>
              <th scope="col" className="table__num">Quantidade</th>
              <th scope="col" className="table__num">Valor unitário</th>
              <th scope="col" className="table__num">Subtotal</th>
            </tr>
          </thead>
          <tbody>
            {pedido.itens.map((item) => (
              <tr key={item.id}>
                <td>{item.produtoCodigo || '—'}</td>
                <td className="table__num">
                  {item.quantidade}
                  {item.quantidadeSolicitada != null && <small> de {item.quantidadeSolicitada} solicitadas</small>}
                </td>
                <td className="table__num">{formatarMoeda(item.valorUnitario)}</td>
                <td className="table__num">{formatarMoeda(item.valorTotal)}</td>
              </tr>
            ))}
          </tbody>
          <tfoot>
            <tr>
              <th scope="row" colSpan={3}>Total do pedido</th>
              <td className="table__num"><strong>{formatarMoeda(pedido.valorTotal)}</strong></td>
            </tr>
          </tfoot>
        </table>
      </TablePanel>
    </Modal>
  )
}
