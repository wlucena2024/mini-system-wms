import { PageHeader } from '../components/PageHeader'
import { ArrowDownLeft, CalendarRange, ChartColumn, LayoutDashboard, RotateCcw, ShoppingCart, Wallet } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { Button } from '../components/Button'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { FieldError } from '../components/FieldError'
import { PedidosBarChart } from '../components/PedidosBarChart'
import { Spinner } from '../components/Spinner'
import { ValorBarChart } from '../components/ValorBarChart'
import { useDashboard } from '../hooks/useDashboard'
import { usePeriodoDashboard } from '../hooks/useConsultasOperacionais'
import { useAuth } from '../auth/AuthContext'
import { formatarMoeda } from '../utils/moeda'
import {
  descreverJanela,
  formatarDataIso,
  normalizarDias,
  periodoDaSemana,
} from '../utils/semana'

export function DashboardPage() {
  const estrategiaQuery = usePeriodoDashboard()
  const { usuario } = useAuth()
  const chavePreferencia = 'pontewms:janela-dashboard:' + usuario?.armazemId + ':' + usuario?.id
  const [preferencia, setPreferencia] = useState(() => localStorage.getItem(chavePreferencia) ?? '')
  const diasSemana = normalizarDias(preferencia ? Number(preferencia) : estrategiaQuery.data?.diasSemanaDashboard)
  const semanaPadrao = periodoDaSemana(diasSemana)

  const [inicio, setInicio] = useState('')
  const [fim, setFim] = useState('')
  // Enquanto o usuario nao mexer nos filtros, eles acompanham a estrategia.
  const editadoManualmente = useRef(false)

  // Preenche os filtros ao abrir a tela (apos carregar a estrategia) e
  // reaplica se a estrategia mudar, desde que o usuario nao tenha editado.
  useEffect(() => {
    if (estrategiaQuery.isLoading || editadoManualmente.current) {
      return
    }
    const periodo = periodoDaSemana(diasSemana)
    setInicio(periodo.inicio)
    setFim(periodo.fim)
  }, [estrategiaQuery.isLoading, diasSemana])

  const periodoCompleto = inicio !== '' && fim !== ''
  const periodoInvertido = periodoCompleto && inicio > fim
  const periodoValido = periodoCompleto && !periodoInvertido

  // Mesmo periodo (e mesma regra de semana) para pedidos e financeiro.
  const { relatorioQuery, financeiroQuery } = useDashboard(
      periodoValido ? { inicio, fim } : null,
  )

  const foraDaSemanaPadrao = inicio !== semanaPadrao.inicio || fim !== semanaPadrao.fim

  function handleInicio(valor: string) {
    editadoManualmente.current = true
    setInicio(valor)
  }

  function handleFim(valor: string) {
    editadoManualmente.current = true
    setFim(valor)
  }

  function restaurarSemanaPadrao() {
    editadoManualmente.current = false
    setInicio(semanaPadrao.inicio)
    setFim(semanaPadrao.fim)
  }

  function alterarPreferencia(valor: string) {
    setPreferencia(valor)
    editadoManualmente.current = false
    if (valor) localStorage.setItem(chavePreferencia, valor)
    else localStorage.removeItem(chavePreferencia)
    const periodo = periodoDaSemana(normalizarDias(valor ? Number(valor) : estrategiaQuery.data?.diasSemanaDashboard))
    setInicio(periodo.inicio)
    setFim(periodo.fim)
  }

  return (
      <section className="page">
        <PageHeader title="Dashboard" icon={LayoutDashboard} description="Pedidos e movimentação financeira no período selecionado." highlight />

        {/* ---------- Periodo (compartilhado) ---------- */}
        <section className="panel report-period" aria-label="Período">
          <h2 className="panel__title"><CalendarRange size={18} aria-hidden="true" /> Período</h2>

          <div className="filters">
            <label className="field">
              <span className="field__label">Minha janela padrão</span>
              <select className="field__input" value={preferencia}
                onChange={(evento) => alterarPreferencia(evento.target.value)}>
                <option value="">Padrão da unidade</option>
                {[1, 2, 3, 4, 5, 6, 7].map((dias) => (
                  <option key={dias} value={dias}>{descreverJanela(dias)}</option>
                ))}
              </select>
            </label>
            <div className="field">
              <label className="field__label" htmlFor="dash-inicio">
                Início
              </label>
              <input
                  id="dash-inicio"
                  className="field__input"
                  type="date"
                  value={inicio}
                  aria-invalid={periodoInvertido}
                  aria-describedby={periodoInvertido ? 'dash-periodo-error' : undefined}
                  onChange={(e) => handleInicio(e.target.value)}
              />
            </div>
            <div className="field">
              <label className="field__label" htmlFor="dash-fim">
                Fim
              </label>
              <input
                  id="dash-fim"
                  className="field__input"
                  type="date"
                  value={fim}
                  aria-invalid={periodoInvertido}
                  aria-describedby={periodoInvertido ? 'dash-periodo-error' : undefined}
                  onChange={(e) => handleFim(e.target.value)}
              />
            </div>
            {foraDaSemanaPadrao && (
                <div className="filters__actions">
                  <Button type="button" variant="secondary" size="sm" onClick={restaurarSemanaPadrao}>
                    <RotateCcw size={14} aria-hidden="true" /> Semana padrão
                  </Button>
                </div>
            )}
          </div>

          <FieldError
              id="dash-periodo-error"
              message={periodoInvertido ? 'A data inicial não pode ser maior que a final.' : undefined}
          />

          <p className="window-hint">
            Janela padrão {descreverJanela(diasSemana)} ({diasSemana}{' '}
            {diasSemana === 1 ? 'dia' : 'dias'}) — nesta semana, de{' '}
            {formatarDataIso(semanaPadrao.inicio)} a {formatarDataIso(semanaPadrao.fim)}.
          </p>

          {!periodoValido && (
              <EmptyState
                  title="Período incompleto"
                  message="Informe uma data inicial e uma final válidas para ver os dados."
              />
          )}
        </section>

        {periodoValido && (
            <div className="report-results">
              {/* ---------- Movimentacao financeira ---------- */}
              <section className="panel" aria-label="Movimentação financeira">
                <h2 className="panel__title">
                  <Wallet size={18} aria-hidden="true" /> Movimentação financeira
                </h2>

                {financeiroQuery.isLoading && <Spinner label="Carregando valores..." />}
                {financeiroQuery.isError && (
                    <ErrorState
                        message="Não foi possível carregar a movimentação financeira."
                        onRetry={() => financeiroQuery.refetch()}
                    />
                )}
                {financeiroQuery.isSuccess && (
                    <>
                      <div className="stat-grid stat-grid--mb">
                        <div className="stat-card">
                          <span className="stat-card__icon"><ArrowDownLeft size={16} aria-hidden="true" /></span>
                          <span className="stat-card__label">Entradas (recebimentos)</span>
                          <span className="stat-card__value">
                      {formatarMoeda(financeiroQuery.data.entradas)}
                    </span>
                          <span className="stat-card__hint">Notas confirmadas no período</span>
                        </div>
                        <div className="stat-card">
                          <span className="stat-card__icon"><ShoppingCart size={16} aria-hidden="true" /></span>
                          <span className="stat-card__label">Vendas (pedidos)</span>
                          <span className="stat-card__value">
                      {formatarMoeda(financeiroQuery.data.vendas)}
                    </span>
                          <span className="stat-card__hint">
                      Físico {formatarMoeda(financeiroQuery.data.vendasFisico)} · Virtual{' '}
                            {formatarMoeda(financeiroQuery.data.vendasVirtual)}
                    </span>
                        </div>
                        <div className="stat-card stat-card--brand">
                          <span className="stat-card__icon"><Wallet size={16} aria-hidden="true" /></span>
                          <span className="stat-card__label">Total movimentado</span>
                          <span className="stat-card__value">
                      {formatarMoeda(financeiroQuery.data.totalMovimentado)}
                    </span>
                          <span className="stat-card__hint">Entradas + vendas</span>
                        </div>
                      </div>

                      <ValorBarChart
                          titulo="Valor movimentado no período"
                          subtitulo={`Total: ${formatarMoeda(financeiroQuery.data.totalMovimentado)}`}
                          gradientId="grad-financeiro"
                          vazioMensagem="Nenhum valor movimentado. Informe o valor unitário nos recebimentos e confirme-os para ver os valores."
                          barras={[
                            {
                              nome: 'Entradas',
                              valor: financeiroQuery.data.entradas,
                              de: '#4ade80',
                              ate: 'var(--color-success)',
                            },
                            {
                              nome: 'Vendas físico',
                              valor: financeiroQuery.data.vendasFisico,
                              de: 'var(--color-chart-navy-light)',
                              ate: 'var(--color-primary)',
                            },
                            {
                              nome: 'Vendas virtual',
                              valor: financeiroQuery.data.vendasVirtual,
                              de: 'var(--color-chart-orange-light)',
                              ate: 'var(--color-accent)',
                            },
                          ]}
                      />
                    </>
                )}
              </section>

              {/* ---------- Pedidos fisico vs virtual ---------- */}
              <section className="panel" aria-label="Balanço de pedidos">
                <h2 className="panel__title"><ChartColumn size={18} aria-hidden="true" /> Pedidos físicos e virtuais</h2>

                {relatorioQuery.isLoading && <Spinner label="Carregando relatório..." />}
                {relatorioQuery.isError && (
                    <ErrorState
                        message="Não foi possível carregar o relatório de pedidos."
                        onRetry={() => relatorioQuery.refetch()}
                    />
                )}
                {relatorioQuery.isSuccess && (
                    <div className="chart-grid">
                      <PedidosBarChart
                          titulo="Quantidade de pedidos"
                          unidade="pedidos"
                          fisico={relatorioQuery.data.qtdFisico}
                          virtual={relatorioQuery.data.qtdVirtual}
                          gradientId="grad-pedidos"
                      />
                      <PedidosBarChart
                          titulo="Total de unidades"
                          unidade="unidades"
                          fisico={relatorioQuery.data.totalUnidadesFisico}
                          virtual={relatorioQuery.data.totalUnidadesVirtual}
                          gradientId="grad-unidades"
                      />
                    </div>
                )}
              </section>
            </div>
        )}
      </section>
  )
}
