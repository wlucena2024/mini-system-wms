import type {
  StatusExpedicao,
  StatusPedido,
  StatusRecebimento,
} from '../api/types'

type StatusValue = StatusPedido | StatusRecebimento | StatusExpedicao | string

// Mapeia cada status para um tom de cor semântico via classe CSS.
const TONE_BY_STATUS: Record<string, string> = {
  // Pedido
  RESERVADO: 'info',
  BAIXADO: 'warning',
  SEPARADO: 'info',
  CONFERIDO: 'success',
  EXPEDIDO: 'success',
  CANCELADO: 'neutral',
  // Recebimento
  RASCUNHO: 'warning',
  CONFIRMADO: 'success',
  // Expedição
  PENDENTE: 'warning',
  PREPARADA: 'warning',
  COLETADA: 'info',
  ENTREGUE: 'success',
  // Situação de cadastro (produto)
  ATIVO: 'success',
  INATIVO: 'neutral',
  // Tipo de movimentação (log de estoque)
  ENTRADA: 'success',
  SAIDA: 'danger',
  ESTORNO_RECEBIMENTO: 'warning',
  ESTORNO_EXPEDICAO: 'info',
  RESERVA: 'neutral',
  LIBERACAO_RESERVA: 'neutral',
}

const LABEL_BY_STATUS: Record<string, string> = {
  RESERVADO: 'Reservado',
  BAIXADO: 'Baixado',
  SEPARADO: 'Separado',
  CONFERIDO: 'Conferido',
  EXPEDIDO: 'Expedido',
  CANCELADO: 'Cancelado',
  RASCUNHO: 'Rascunho',
  CONFIRMADO: 'Confirmado',
  PENDENTE: 'Pendente',
  PREPARADA: 'Preparada',
  COLETADA: 'Coletada',
  ENTREGUE: 'Entregue',
  // Situação de cadastro (produto)
  ATIVO: 'Ativo',
  INATIVO: 'Inativo',
  // Tipo de movimentação (log de estoque)
  ENTRADA: 'Entrada',
  SAIDA: 'Saída',
  ESTORNO_RECEBIMENTO: 'Estorno de recebimento',
  ESTORNO_EXPEDICAO: 'Estorno de expedição',
  RESERVA: 'Reserva',
  LIBERACAO_RESERVA: 'Liberação de reserva',
}

interface StatusBadgeProps {
  status: StatusValue
}

export function StatusBadge({ status }: StatusBadgeProps) {
  const tone = TONE_BY_STATUS[status] ?? 'neutral'
  const label = LABEL_BY_STATUS[status] ?? status
  return <span className={`badge status-badge badge--${tone}`}>{label}</span>
}
