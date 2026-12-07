import { AlertTriangle, ArrowUpRight, BellRing, CircleCheck, ClipboardList, Eye } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router-dom'
import type { AlertaOperacional, EstadoAlerta, TipoAlerta } from '../api/alertas'
import { useAuth } from '../auth/AuthContext'
import { podeAcessarRota, ROTAS_COLETORES_SAIDA } from '../auth/permissoesTelas'
import { Button } from '../components/Button'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { PageHeader } from '../components/PageHeader'
import { Spinner } from '../components/Spinner'
import { SITUAÇÕES_TRATATIVA, TratativaAlerta } from '../components/TratativaAlerta'
import { useAlertasOperacionais, useMarcarAlertaLido, useResumoAlertas } from '../hooks/useAlertas'
import { useToast } from '../hooks/useToast'
import { formatarDataIso } from '../utils/semana'
import '../styles/central-alertas.css'

const estados = [
  { id: 'ABERTOS', rotulo: 'Em aberto', total: 'abertos', icon: ClipboardList },
  { id: 'CRITICOS', rotulo: 'Críticos', total: 'criticos', icon: AlertTriangle },
  { id: 'ATENCAO', rotulo: 'Atenção', total: 'atencao', icon: BellRing },
  { id: 'RESOLVIDOS', rotulo: 'Resolvidos', total: 'resolvidos', icon: CircleCheck },
] as const

const tipos = {
  ESTOQUE_BAIXO: { rotulo: 'Estoque', rota: '/estoque', acao: 'Abrir saldo', parametro: 'produto' },
  PEDIDO_ATRASADO: { rotulo: 'Pedidos', rota: '/pedidos', acao: 'Abrir pedido', parametro: 'pedido' },
  DIVERGENCIA_SEPARACAO: {
    rotulo: 'Separação', rota: ROTAS_COLETORES_SAIDA.separacao, acao: 'Abrir separação', parametro: 'documento',
  },
  BLOQUEIO_LOTE: { rotulo: 'Lote bloqueado', rota: '/estoque/lotes/rastreabilidade', acao: 'Rastrear lote', parametro: 'id' },
  VALIDADE_LOTE: { rotulo: 'Validade de lote', rota: '/estoque/lotes', acao: 'Abrir saldo do lote', parametro: 'saldo' },
  RECEBIMENTO_ATRASADO: { rotulo: 'Recebimento atrasado', rota: '/recebimentos/previsoes', acao: 'Abrir previsão', parametro: 'id' },
  DIVERGENCIA_RECEBIMENTO: { rotulo: 'Divergência de recebimento', rota: '/recebimentos/previsoes', acao: 'Abrir previsão', parametro: 'id' },
  COLETA_ATRASADA: { rotulo: 'Coleta atrasada', rota: '/cargas', acao: 'Abrir carga', parametro: 'carga' },
  ENTREGA_ATRASADA: { rotulo: 'Entrega atrasada', rota: '/cargas', acao: 'Abrir carga', parametro: 'carga' },
  DIVERGENCIA_INVENTARIO: { rotulo: 'Inventário', rota: '/estoque/inventario', acao: 'Abrir contagem', parametro: 'contagem' },
} as const

const dataHora = new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short', timeStyle: 'short' })
const duracao = new Intl.NumberFormat('pt-BR')

function tempoDecorrido(inicio: string, fim: string | null) {
  const minutos = Math.max(0, Math.floor(((fim ? new Date(fim).getTime() : Date.now()) - new Date(inicio).getTime()) / 60_000))
  if (!Number.isFinite(minutos)) return '—'
  if (minutos < 1) return 'Menos de 1 min'
  if (minutos < 60) return duracao.format(minutos) + ' min'
  if (minutos < 1440) return duracao.format(Math.floor(minutos / 60)) + ' h'
  const dias = Math.floor(minutos / 1440)
  return duracao.format(dias) + (dias === 1 ? ' dia' : ' dias')
}

export function CentralAlertasPage() {
  const { usuario } = useAuth()
  const { showToast } = useToast()
  const resumo = useResumoAlertas()
  const [estado, setEstado] = useState<EstadoAlerta>('ABERTOS')
  const [tipo, setTipo] = useState<TipoAlerta | ''>('')
  const [pagina, setPagina] = useState(0)
  const [emTratativa, setEmTratativa] = useState<AlertaOperacional | null>(null)
  const fila = useAlertasOperacionais(estado, tipo, pagina)
  const marcarLido = useMarcarAlertaLido()

  const opcoes = (Object.keys(tipos) as TipoAlerta[]).filter((chave) =>
    chave === 'ESTOQUE_BAIXO' || podeAcessarRota(usuario, tipos[chave].rota))

  async function registrarLeitura(id: number) {
    try {
      await marcarLido.mutateAsync(id)
    } catch (erro) {
      showToast(erro instanceof Error ? erro.message : 'Não foi possível registrar a leitura.', 'error')
    }
  }

  function acaoDoAlerta(alerta: AlertaOperacional) {
    const destino = alerta.tipo === 'DIVERGENCIA_SEPARACAO' && alerta.resolvidoEm
      ? tipos.PEDIDO_ATRASADO : tipos[alerta.tipo]
    if (!podeAcessarRota(usuario, destino.rota)) return null
    return <Link className="btn btn--secondary btn--sm"
      to={`${destino.rota}?${destino.parametro}=${alerta.destinoId}`}>
      {destino.acao}<ArrowUpRight size={15} aria-hidden="true" />
    </Link>
  }

  return (
    <section className="page">
      <PageHeader title="Central de Alertas" icon={BellRing}
        description="Acompanhe as pendências da unidade e acesse os registros que precisam de intervenção." highlight />

      <section className="central-alertas-resumo" aria-label="Situação dos alertas">
        {estados.map(({ id, rotulo, total, icon: Icon }) => (
          <button key={id} type="button" aria-pressed={estado === id}
            className="stat-card central-alertas-indicador"
            onClick={() => { setEstado(id); setPagina(0) }}>
            <span className="stat-card__icon"><Icon size={17} aria-hidden="true" /></span>
            <span className="stat-card__label">{rotulo}</span>
            <strong className="stat-card__value">{resumo.data?.[total] ?? '—'}</strong>
          </button>
        ))}
      </section>

      {resumo.isError && <ErrorState message="Não foi possível atualizar os totais." onRetry={() => resumo.refetch()} />}

      <section className="panel" aria-label="Fila de alertas">
        <div className="central-alertas-cabecalho">
          <div>
            <h2 className="panel__title">{estados.find(({ id }) => id === estado)?.rotulo}</h2>
            {estado !== 'RESOLVIDOS' && <p className="field__hint">As pendências ficam em aberto até o WMS registrar a regularização.</p>}
          </div>
          <label className="field">
            <span className="field__label">Área</span>
            <select className="field__input" value={tipo}
              onChange={(evento) => { setTipo(evento.target.value as TipoAlerta | ''); setPagina(0) }}>
              <option value="">Todas as áreas</option>
              {opcoes.map((chave) => <option key={chave} value={chave}>{tipos[chave].rotulo}</option>)}
            </select>
          </label>
        </div>

        {fila.isPending && <Spinner label="Carregando alertas..." />}
        {fila.isError && <ErrorState message="Não foi possível carregar a fila de alertas." onRetry={() => fila.refetch()} />}
        {fila.data?.alertas.length === 0 && (
          <EmptyState title="Nenhum alerta nesta seleção"
            message={pagina > 0 ? 'Volte à página anterior para ver os alertas atualizados.' : 'Os alertas que corresponderem aos filtros aparecerão aqui.'} />
        )}
        {fila.data && fila.data.alertas.length > 0 && (
          <ul className="central-alertas-lista">
            {fila.data.alertas.map((alerta) => (
              <li key={alerta.id} className="central-alertas-item">
                <div className="central-alertas-info">
                  <div className="central-alertas-etiquetas">
                    <span className={`badge badge--${alerta.resolvidoEm ? 'success' : alerta.critico ? 'danger' : 'warning'}`}>
                      {alerta.resolvidoEm ? 'Resolvido' : alerta.critico ? 'Crítico' : 'Atenção'}
                    </span>
                    <span>{tipos[alerta.tipo].rotulo}</span>
                    {!alerta.lido && !alerta.resolvidoEm && <span className="central-alertas-nao-lido">Não lido</span>}
                  </div>
                  <h3>{alerta.titulo}</h3>
                  <p>{alerta.detalhe}</p>
                  {alerta.tratativa && <p>
                    {alerta.tratativa.responsavel} · {formatarDataIso(alerta.tratativa.prazo)} · {SITUAÇÕES_TRATATIVA[alerta.tratativa.situacao]}
                    {alerta.tratativa.atrasada && <strong className="badge badge--danger">Prazo vencido</strong>}
                  </p>}
                  <small>
                    {alerta.resolvidoEm
                      ? `Resolvido em ${dataHora.format(new Date(alerta.resolvidoEm))} · ${tempoDecorrido(alerta.abertoEm, alerta.resolvidoEm)} em aberto`
                      : `${tempoDecorrido(alerta.abertoEm, null)} em aberto · Desde ${dataHora.format(new Date(alerta.abertoEm))}`}
                  </small>
                </div>
                <div className="central-alertas-acoes">
                  {acaoDoAlerta(alerta)}
                  {(!alerta.resolvidoEm || alerta.tratativa) && <Button variant="secondary" size="sm"
                    onClick={() => setEmTratativa(alerta)}>{alerta.resolvidoEm ? 'Ver tratativa' : 'Tratar alerta'}</Button>}
                  {!alerta.lido && !alerta.resolvidoEm && (
                    <Button variant="ghost" size="sm" iconLeft={<Eye size={15} aria-hidden="true" />}
                      loading={marcarLido.isPending && marcarLido.variables === alerta.id}
                      disabled={marcarLido.isPending} onClick={() => void registrarLeitura(alerta.id)}>
                      Marcar como lido
                    </Button>
                  )}
                </div>
              </li>
            ))}
          </ul>
        )}
        {(pagina > 0 || fila.data?.temMais) && <div className="central-alertas-paginacao">
          <Button variant="secondary" size="sm" disabled={pagina === 0} onClick={() => setPagina(pagina - 1)}>Anterior</Button>
          <span>Página {pagina + 1}</span>
          <Button variant="secondary" size="sm" disabled={!fila.data?.temMais} onClick={() => setPagina(pagina + 1)}>Próxima</Button>
        </div>}
      </section>
      {emTratativa && <TratativaAlerta alerta={emTratativa} fechar={() => setEmTratativa(null)} />}
    </section>
  )
}
