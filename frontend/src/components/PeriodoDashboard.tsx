import { CalendarRange, RotateCcw } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import { useAuth } from '../auth/AuthContext'
import { usePeriodoDashboard } from '../hooks/useConsultasOperacionais'
import { descreverJanela, formatarDataIso, normalizarDias, periodoDaSemana } from '../utils/semana'
import { Button } from './Button'
import { EmptyState } from './EmptyState'
import { FieldError } from './FieldError'

export interface PeriodoSelecionado {
  inicio: string
  fim: string
}

export function PeriodoDashboard({ children, titulo = 'Período' }: {
  children: (periodo: PeriodoSelecionado) => ReactNode
  titulo?: string
}) {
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
    <>
      <section className="panel report-period" aria-label={titulo}>
        <h2 className="panel__title"><CalendarRange size={18} aria-hidden="true" /> {titulo}</h2>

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

      {periodoValido && children({ inicio, fim })}
    </>
  )
}
