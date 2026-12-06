import { ArrowRight, ArrowUpRight, Boxes, ChartColumn, CircleCheck, Clock3, ListChecks, PackageOpen, ScanBarcode, Truck } from 'lucide-react'
import { useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { ROTAS_COLETORES_SAIDA, temPermissaoTela } from '../auth/permissoesTelas'
import { Button } from '../components/Button'
import { DashboardCanaisPedidos } from '../components/DashboardCanaisPedidos'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { formatarQuantidade, ProgressoIndicador } from '../components/IndicadoresDashboard'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { Spinner } from '../components/Spinner'
import { StatusBadge } from '../components/StatusBadge'
import { usePedidosDoTracking, useTrackingPedidos } from '../hooks/useDashboard'
import type { GrupoPedido } from '../hooks/useDashboard'
import { formatarDataIso } from '../utils/semana'

const grupos = [
  { id: 'ABERTOS', campo: 'abertos', titulo: 'Em aberto', icon: PackageOpen, tom: 'azul' },
  { id: 'RESERVADOS', campo: 'reservados', titulo: 'Reservados', icon: Boxes, tom: 'azul' },
  { id: 'ATRASADOS', campo: 'atrasados', titulo: 'Atrasados', icon: Clock3, tom: 'vermelho', prioridade: 'Prazo vencido' },
  { id: 'SEPARACAO', campo: 'separacao', titulo: 'Em separação', icon: ScanBarcode, tom: 'amarelo', progresso: 'Unidades separadas' },
  { id: 'CONFERENCIA', campo: 'conferencia', titulo: 'Em conferência', icon: ListChecks, tom: 'amarelo', progresso: 'Unidades conferidas', prioridade: 'Conferência em andamento' },
  { id: 'CONFERIDOS', campo: 'conferidos', titulo: 'Conferidos', icon: CircleCheck, tom: 'azul', progresso: 'Unidades conferidas', prioridade: 'Aguardam expedição' },
  { id: 'EXPEDIDOS', campo: 'expedidos', titulo: 'Expedidos', icon: Truck, tom: 'verde' },
] as const

export function DashboardPage() {
  const tracking = useTrackingPedidos()
  const [grupo, setGrupo] = useState<GrupoPedido | null>(null)
  const [pagina, setPagina] = useState(0)
  const origem = useRef<HTMLButtonElement | null>(null)
  const dados = tracking.data
  const maior = Math.max(1, ...grupos.map(({ campo }) => dados?.[campo] ?? 0))

  function abrir(id: GrupoPedido, botao: HTMLButtonElement) {
    origem.current = botao
    setPagina(0)
    setGrupo(id)
  }

  function fechar() {
    setGrupo(null)
    origem.current?.focus()
  }

  return (
    <section className="page">
      <PageHeader title="Tracking de pedidos" icon={PackageOpen}
        description="Acompanhe as reservas, os atrasos e o avanço dos pedidos." highlight />

      {tracking.isPending && <Spinner label="Carregando tracking de pedidos..." />}
      {tracking.isError && <ErrorState message="Não foi possível carregar o tracking de pedidos." onRetry={() => tracking.refetch()} />}
      {dados && <>
        <section className="tracking-cards" aria-label="Indicadores de pedidos">
          {grupos.map(({ id, titulo, campo, icon: Icon, tom }) => (
            <button key={id} type="button" className={`stat-card tracking-card indicador--${tom}`}
              aria-haspopup="dialog" onClick={(evento) => abrir(id, evento.currentTarget)}>
              <span className="stat-card__icon"><Icon size={18} aria-hidden="true" /></span>
              <ArrowUpRight size={15} className="tracking-card__shortcut" aria-hidden="true" />
              <span className="stat-card__label">{titulo}</span>
              <strong className="stat-card__value">{formatarQuantidade(dados[campo])}</strong>
            </button>
          ))}
        </section>

        <div className="tracking-overview">
          <section className="panel" aria-label="Gráfico de pedidos por indicador">
            <h2 className="panel__title"><ChartColumn size={18} aria-hidden="true" /> Pedidos por indicador</h2>
            <p className="field__hint">Retiradas imediatas no balcão saem da fila após a baixa.</p>
            <div className="tracking-grafico">
              {grupos.map(({ id, titulo, campo, tom }) => (
                <button type="button" key={id} className={`tracking-grafico__linha indicador--${tom}`}
                  aria-haspopup="dialog" onClick={(evento) => abrir(id, evento.currentTarget)}>
                  <span>{titulo}</span>
                  <span className="tracking-grafico__fundo" aria-hidden="true">
                    <span style={{ width: `${dados[campo] / maior * 100}%` }} />
                  </span>
                  <strong>{formatarQuantidade(dados[campo])}</strong>
                </button>
              ))}
            </div>
          </section>
          <section className="panel tracking-priorities" aria-labelledby="tracking-priorities-title">
            <h2 id="tracking-priorities-title" className="panel__title">Prioridades dos pedidos</h2>
            <ul>
              {grupos.filter((indicador) => 'prioridade' in indicador).map(({ id, titulo, prioridade, campo, icon: Icon, tom }) => (
                <li key={id}>
                  <button type="button" className={`tracking-priorities__row indicador--${tom}`} aria-haspopup="dialog"
                    onClick={(evento) => abrir(id, evento.currentTarget)}>
                    <span className="tracking-priorities__icon" aria-hidden="true"><Icon size={18} /></span>
                    <span>{titulo}<small>{prioridade}</small></span>
                    <strong>{formatarQuantidade(dados[campo])}</strong>
                    <ArrowRight size={15} aria-hidden="true" />
                  </button>
                </li>
              ))}
            </ul>
            <p className="tracking-priorities__note">Prazo da unidade de {dados.prazoDias}{' '}
              {dados.prazoDias === 1 ? 'dia corrido' : 'dias corridos'} após a criação.</p>
          </section>
        </div>
      </>}

      <DashboardCanaisPedidos />
      <PedidosDoIndicador grupo={grupo} pagina={pagina} mudarPagina={setPagina} onClose={fechar} />
    </section>
  )
}

function PedidosDoIndicador({ grupo, pagina, mudarPagina, onClose }: {
  grupo: GrupoPedido | null
  pagina: number
  mudarPagina: (pagina: number) => void
  onClose: () => void
}) {
  const consulta = usePedidosDoTracking(grupo, pagina)
  const { usuario } = useAuth()
  const podeExpedir = temPermissaoTela(usuario, 'EXPEDICOES')
  const podeVerCarga = grupo === 'EXPEDIDOS' && podeExpedir
  const podeAbrirExpedicao = grupo === 'CONFERIDOS' && podeExpedir
    && consulta.data?.pedidos.some((pedido) => pedido.expedicaoId != null)
  const selecionado = grupos.find(({ id }) => id === grupo)
  const progresso = selecionado && 'progresso' in selecionado ? selecionado.progresso : undefined
  return (
    <Modal open={grupo !== null} title={selecionado?.titulo ?? 'Pedidos'} size="wide" onClose={onClose}
      footer={<>
        {pagina > 0 && <Button variant="secondary" onClick={() => mudarPagina(pagina - 1)}>Anterior</Button>}
        {consulta.data?.temMais && <Button variant="secondary" onClick={() => mudarPagina(pagina + 1)}>Próxima</Button>}
        <Button onClick={onClose}>Fechar</Button>
      </>}>
      {consulta.isPending && <Spinner label="Carregando pedidos..." />}
      {consulta.isError && <ErrorState message="Não foi possível carregar os pedidos." onRetry={() => consulta.refetch()} />}
      {consulta.data && (consulta.data.pedidos.length === 0
        ? <EmptyState title="Nenhum pedido" message="Nenhum pedido encontrado neste indicador nesta página." />
        : <>
          <p className="field__hint">Página {pagina + 1}</p>
          <div className="dashboard-tabela tracking-modal-tabela">
            <table className="table">
              <thead><tr><th>Pedido / cliente</th><th>Criado em</th><th>Prazo</th><th>Status</th>{progresso && <th>{progresso}</th>}{podeVerCarga && <th>Transporte</th>}{podeAbrirExpedicao && <th>Expedição</th>}</tr></thead>
              <tbody>{consulta.data.pedidos.map((pedido) => (
                <tr key={pedido.id}>
                  <td><strong>{pedido.numero}</strong>{pedido.cliente && <span className="cell-sub">{pedido.cliente}</span>}</td>
                  <td data-label="Criado em">{formatarDataIso(pedido.data)}{pedido.criadoEm && <span className="cell-sub">{pedido.criadoEm.slice(11, 16)}</span>}</td>
                  <td data-label="Prazo">{formatarDataIso(pedido.prazo)}</td>
                  <td data-label="Status"><StatusBadge status={pedido.statusOperacional ?? (grupo === 'CONFERIDOS' ? 'CONFERIDO' : pedido.status)} /></td>
                  {progresso && <td className="tracking-modal-progresso" data-label={progresso}><ProgressoIndicador parte={pedido.processadas} total={pedido.previstas}
                    rotulo={`${progresso} no pedido ${pedido.numero}`} /></td>}
                  {podeAbrirExpedicao && <td data-label="Expedição">
                    {pedido.expedicaoId != null && <Link to={ROTAS_COLETORES_SAIDA.expedicao + '?documento=' + pedido.expedicaoId}>
                      Abrir expedição
                    </Link>}
                  </td>}
                  {podeVerCarga && <td data-label="Transporte"><Link to={'/cargas?pedido=' + pedido.id}>Ver transporte</Link></td>}
                </tr>
              ))}</tbody>
            </table>
          </div>
        </>)}
    </Modal>
  )
}
