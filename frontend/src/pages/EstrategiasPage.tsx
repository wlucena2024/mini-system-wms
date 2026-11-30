import { PageHeader } from '../components/PageHeader'
import { SlidersHorizontal } from 'lucide-react'
import { useEffect, useState } from 'react'
import type { FormEvent, ReactNode } from 'react'
import type { UseMutationResult, UseQueryResult } from '@tanstack/react-query'
import { ApiError } from '../api/client'
import { useAuth } from '../auth/AuthContext'
import type {
  EstrategiaEstoqueDto,
  EstrategiaExpedicaoDto,
  EstrategiaPedidoDto,
  EstrategiaRecebimentoDto,
  ModoBaixa,
  Violation,
} from '../api/types'
import { Button } from '../components/Button'
import { ErrorState } from '../components/ErrorState'
import { FieldError } from '../components/FieldError'
import { Spinner } from '../components/Spinner'
import {
  useEstrategiaEstoque,
  useEstrategiaExpedicao,
  useEstrategiaPedido,
  useEstrategiaRecebimento,
  useSalvarEstrategiaEstoque,
  useSalvarEstrategiaExpedicao,
  useSalvarEstrategiaPedido,
  useSalvarEstrategiaRecebimento,
} from '../hooks/useEstrategias'
import { useToast } from '../hooks/useToast'
import { descreverJanela, normalizarDias } from '../utils/semana'

function violationsToMap(violations: Violation[]): Record<string, string> {
  const map: Record<string, string> = {}
  for (const v of violations) {
    if (!map[v.field]) {
      map[v.field] = v.message
    }
  }
  return map
}

/**
 * Casca generica de uma area de estrategia: trata loading/erro do GET e expoe o
 * corpo do formulario (children) quando os dados chegam. Cada area controla seu
 * proprio estado/validacao via os hooks de query/mutation passados.
 */
function AreaCard<T>(props: {
  title: string
  query: UseQueryResult<T>
  formId: string
  saving: boolean
  onSubmit: (event: FormEvent) => void
  children: ReactNode
}) {
  const { title, query, formId, saving, onSubmit, children } = props
  return (
      <section className="panel" aria-label={title}>
        <h2 className="panel__title">{title}</h2>

        {query.isLoading && <Spinner label="Carregando estrategia..." />}

        {query.isError && (
            <ErrorState
                message="Nao foi possivel carregar a estrategia."
                onRetry={() => query.refetch()}
            />
        )}

        {query.isSuccess && (
            <form id={formId} className="form" onSubmit={onSubmit} noValidate>
              {children}
              <div className="page__actions">
                <Button type="submit" variant="primary" loading={saving}>
                  {saving ? 'Salvando...' : 'Salvar'}
                </Button>
              </div>
            </form>
        )}
      </section>
  )
}

/** Hook utilitario para tratar o salvar de uma area (toast + 422). */
function useSalvarArea<T>(
    mutation: UseMutationResult<T, unknown, T>,
    setFieldErrors: (map: Record<string, string>) => void,
) {
  const { showToast } = useToast()
  return async function salvar(body: T) {
    setFieldErrors({})
    try {
      await mutation.mutateAsync(body)
      showToast('Estrategia salva.', 'success')
      return true
    } catch (err) {
      if (err instanceof ApiError) {
        if (err.status === 422 && err.violations.length > 0) {
          setFieldErrors(violationsToMap(err.violations))
          return false
        }
        showToast(err.message, 'error')
        return false
      }
      showToast('Nao foi possivel salvar a estrategia.', 'error')
      return false
    }
  }
}

// ============================================================
// ESTOQUE
// ============================================================
function EstoqueArea() {
  const query = useEstrategiaEstoque()
  const mutation = useSalvarEstrategiaEstoque()
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const salvar = useSalvarArea(mutation, setFieldErrors)

  const [estoqueMinimoPadrao, setEstoqueMinimoPadrao] = useState('')
  const [alertaBaixoEstoqueAtivo, setAlertaBaixoEstoqueAtivo] = useState(true)

  useEffect(() => {
    if (query.data) {
      setEstoqueMinimoPadrao(String(query.data.estoqueMinimoPadrao))
      setAlertaBaixoEstoqueAtivo(query.data.alertaBaixoEstoqueAtivo)
    }
  }, [query.data])

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    const padrao = Number(estoqueMinimoPadrao)
    if (estoqueMinimoPadrao.trim() === '' || Number.isNaN(padrao) || padrao < 0) {
      setFieldErrors({
        estoqueMinimoPadrao: 'Informe um valor maior ou igual a zero.',
      })
      return
    }
    const body: EstrategiaEstoqueDto = {
      estoqueMinimoPadrao: padrao,
      alertaBaixoEstoqueAtivo,
    }
    await salvar(body)
  }

  return (
      <AreaCard
          title="Estoque"
          query={query}
          formId="estrategia-estoque-form"
          saving={mutation.isPending}
          onSubmit={handleSubmit}
      >
        <div className="field">
          <label className="field__label" htmlFor="estoque-minimo-padrao">
            Estoque minimo padrao *
          </label>
          <input
              id="estoque-minimo-padrao"
              className="field__input"
              type="number"
              min={0}
              value={estoqueMinimoPadrao}
              aria-invalid={Boolean(fieldErrors.estoqueMinimoPadrao)}
              aria-describedby={
                fieldErrors.estoqueMinimoPadrao ? 'estoque-minimo-padrao-error' : undefined
              }
              onChange={(e) => setEstoqueMinimoPadrao(e.target.value)}
          />
          <FieldError
              id="estoque-minimo-padrao-error"
              message={fieldErrors.estoqueMinimoPadrao}
          />
        </div>

        <div className="field field--checkbox">
          <input
              id="alerta-baixo-estoque"
              type="checkbox"
              checked={alertaBaixoEstoqueAtivo}
              onChange={(e) => setAlertaBaixoEstoqueAtivo(e.target.checked)}
          />
          <label className="field__label" htmlFor="alerta-baixo-estoque">
            Alerta de baixo estoque ativo
          </label>
        </div>
        <FieldError message={fieldErrors.alertaBaixoEstoqueAtivo} />
      </AreaCard>
  )
}

// ============================================================
// PEDIDO
// ============================================================
const MODO_BAIXA_OPTIONS: { value: ModoBaixa; label: string }[] = [
  { value: 'RESERVA', label: 'Reserva' },
  { value: 'BAIXA_DIRETA', label: 'Baixa direta' },
]

function PedidoArea() {
  const query = useEstrategiaPedido()
  const mutation = useSalvarEstrategiaPedido()
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const salvar = useSalvarArea(mutation, setFieldErrors)

  const [modoBaixa, setModoBaixa] = useState<ModoBaixa>('RESERVA')
  const [prefixoFisico, setPrefixoFisico] = useState('')
  const [prefixoVirtual, setPrefixoVirtual] = useState('')
  const [numeroInicialFisico, setNumeroInicialFisico] = useState('')
  const [numeroInicialVirtual, setNumeroInicialVirtual] = useState('')
  const [incremento, setIncremento] = useState('')
  const [numeracaoAutomaticaAtiva, setNumeracaoAutomaticaAtiva] = useState(true)
  const [diasSemanaDashboard, setDiasSemanaDashboard] = useState('7')

  useEffect(() => {
    if (query.data) {
      setModoBaixa(query.data.modoBaixa)
      setPrefixoFisico(query.data.prefixoFisico)
      setPrefixoVirtual(query.data.prefixoVirtual)
      setNumeroInicialFisico(String(query.data.numeroInicialFisico))
      setNumeroInicialVirtual(String(query.data.numeroInicialVirtual))
      setIncremento(String(query.data.incremento))
      setNumeracaoAutomaticaAtiva(query.data.numeracaoAutomaticaAtiva)
      setDiasSemanaDashboard(String(query.data.diasSemanaDashboard ?? 7))
    }
  }, [query.data])

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    const errors: Record<string, string> = {}

    const inicialFisico = Number(numeroInicialFisico)
    const inicialVirtual = Number(numeroInicialVirtual)
    const incr = Number(incremento)
    const dias = Number(diasSemanaDashboard)

    if (numeroInicialFisico.trim() === '' || Number.isNaN(inicialFisico) || inicialFisico <= 0) {
      errors.numeroInicialFisico = 'Informe um valor maior que zero.'
    }
    if (numeroInicialVirtual.trim() === '' || Number.isNaN(inicialVirtual) || inicialVirtual <= 0) {
      errors.numeroInicialVirtual = 'Informe um valor maior que zero.'
    }
    if (incremento.trim() === '' || Number.isNaN(incr) || incr <= 0) {
      errors.incremento = 'Informe um valor maior que zero.'
    }
    if (
        diasSemanaDashboard.trim() === '' ||
        !Number.isInteger(dias) ||
        dias < 1 ||
        dias > 7
    ) {
      errors.diasSemanaDashboard = 'Informe um número inteiro entre 1 e 7.'
    }
    if (Object.keys(errors).length > 0) {
      setFieldErrors(errors)
      return
    }

    const body: EstrategiaPedidoDto = {
      modoBaixa,
      prefixoFisico: prefixoFisico.trim(),
      prefixoVirtual: prefixoVirtual.trim(),
      numeroInicialFisico: inicialFisico,
      numeroInicialVirtual: inicialVirtual,
      incremento: incr,
      numeracaoAutomaticaAtiva,
      diasSemanaDashboard: dias,
    }
    await salvar(body)
  }

  return (
      <AreaCard
          title="Pedido"
          query={query}
          formId="estrategia-pedido-form"
          saving={mutation.isPending}
          onSubmit={handleSubmit}
      >
        <div className="field">
          <label className="field__label" htmlFor="pedido-modo-baixa">
            Modo de baixa
          </label>
          <select
              id="pedido-modo-baixa"
              className="field__input"
              value={modoBaixa}
              aria-invalid={Boolean(fieldErrors.modoBaixa)}
              aria-describedby={fieldErrors.modoBaixa ? 'pedido-modo-baixa-error' : undefined}
              onChange={(e) => setModoBaixa(e.target.value as ModoBaixa)}
          >
            {MODO_BAIXA_OPTIONS.map((opt) => (
                <option key={opt.value} value={opt.value}>
                  {opt.label}
                </option>
            ))}
          </select>
          <FieldError id="pedido-modo-baixa-error" message={fieldErrors.modoBaixa} />
        </div>

        <div className="field">
          <label className="field__label" htmlFor="pedido-prefixo-fisico">
            Prefixo fisico
          </label>
          <input
              id="pedido-prefixo-fisico"
              className="field__input"
              type="text"
              value={prefixoFisico}
              aria-invalid={Boolean(fieldErrors.prefixoFisico)}
              aria-describedby={
                fieldErrors.prefixoFisico ? 'pedido-prefixo-fisico-error' : undefined
              }
              onChange={(e) => setPrefixoFisico(e.target.value)}
          />
          <FieldError id="pedido-prefixo-fisico-error" message={fieldErrors.prefixoFisico} />
        </div>

        <div className="field">
          <label className="field__label" htmlFor="pedido-prefixo-virtual">
            Prefixo virtual
          </label>
          <input
              id="pedido-prefixo-virtual"
              className="field__input"
              type="text"
              value={prefixoVirtual}
              aria-invalid={Boolean(fieldErrors.prefixoVirtual)}
              aria-describedby={
                fieldErrors.prefixoVirtual ? 'pedido-prefixo-virtual-error' : undefined
              }
              onChange={(e) => setPrefixoVirtual(e.target.value)}
          />
          <FieldError
              id="pedido-prefixo-virtual-error"
              message={fieldErrors.prefixoVirtual}
          />
        </div>

        <div className="field">
          <label className="field__label" htmlFor="pedido-numero-inicial-fisico">
            Numero inicial fisico *
          </label>
          <input
              id="pedido-numero-inicial-fisico"
              className="field__input"
              type="number"
              min={1}
              value={numeroInicialFisico}
              aria-invalid={Boolean(fieldErrors.numeroInicialFisico)}
              aria-describedby={
                fieldErrors.numeroInicialFisico
                    ? 'pedido-numero-inicial-fisico-error'
                    : undefined
              }
              onChange={(e) => setNumeroInicialFisico(e.target.value)}
          />
          <FieldError
              id="pedido-numero-inicial-fisico-error"
              message={fieldErrors.numeroInicialFisico}
          />
        </div>

        <div className="field">
          <label className="field__label" htmlFor="pedido-numero-inicial-virtual">
            Numero inicial virtual *
          </label>
          <input
              id="pedido-numero-inicial-virtual"
              className="field__input"
              type="number"
              min={1}
              value={numeroInicialVirtual}
              aria-invalid={Boolean(fieldErrors.numeroInicialVirtual)}
              aria-describedby={
                fieldErrors.numeroInicialVirtual
                    ? 'pedido-numero-inicial-virtual-error'
                    : undefined
              }
              onChange={(e) => setNumeroInicialVirtual(e.target.value)}
          />
          <FieldError
              id="pedido-numero-inicial-virtual-error"
              message={fieldErrors.numeroInicialVirtual}
          />
        </div>

        <div className="field">
          <label className="field__label" htmlFor="pedido-incremento">
            Incremento *
          </label>
          <input
              id="pedido-incremento"
              className="field__input"
              type="number"
              min={1}
              value={incremento}
              aria-invalid={Boolean(fieldErrors.incremento)}
              aria-describedby={fieldErrors.incremento ? 'pedido-incremento-error' : undefined}
              onChange={(e) => setIncremento(e.target.value)}
          />
          <FieldError id="pedido-incremento-error" message={fieldErrors.incremento} />
        </div>

        <div className="field">
          <label className="field__label" htmlFor="pedido-dias-semana-dashboard">
            Dias da semana do Dashboard *
          </label>
          <input
              id="pedido-dias-semana-dashboard"
              className="field__input"
              type="number"
              min={1}
              max={7}
              step={1}
              value={diasSemanaDashboard}
              aria-invalid={Boolean(fieldErrors.diasSemanaDashboard)}
              aria-describedby="pedido-dias-semana-dashboard-hint pedido-dias-semana-dashboard-error"
              onChange={(e) => setDiasSemanaDashboard(e.target.value)}
          />
          <p className="field__hint" id="pedido-dias-semana-dashboard-hint">
            Janela exibida por padrão no Dashboard:{' '}
            {descreverJanela(normalizarDias(Number(diasSemanaDashboard)))}. Use 7 para segunda a
            domingo, 5 para segunda a sexta.
          </p>
          <FieldError
              id="pedido-dias-semana-dashboard-error"
              message={fieldErrors.diasSemanaDashboard}
          />
        </div>

        <div className="field field--checkbox">
          <input
              id="pedido-numeracao-automatica"
              type="checkbox"
              checked={numeracaoAutomaticaAtiva}
              onChange={(e) => setNumeracaoAutomaticaAtiva(e.target.checked)}
          />
          <label className="field__label" htmlFor="pedido-numeracao-automatica">
            Numeracao automatica ativa
          </label>
        </div>
        <FieldError message={fieldErrors.numeracaoAutomaticaAtiva} />
      </AreaCard>
  )
}

// ============================================================
// RECEBIMENTO
// ============================================================
function RecebimentoArea() {
  const { usuario } = useAuth()
  const ehArmazem = usuario?.armazemTipo === 'ARMAZEM'
  const query = useEstrategiaRecebimento()
  const mutation = useSalvarEstrategiaRecebimento()
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const salvar = useSalvarArea(mutation, setFieldErrors)

  const [autoConfirmar, setAutoConfirmar] = useState(false)
  const [coletorAtivo, setColetorAtivo] = useState(false)

  useEffect(() => {
    if (query.data) {
      setAutoConfirmar(query.data.autoConfirmar)
      setColetorAtivo(query.data.coletorAtivo)
    }
  }, [query.data])

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    const body: EstrategiaRecebimentoDto = { autoConfirmar, coletorAtivo: ehArmazem || coletorAtivo }
    await salvar(body)
  }

  return (
      <AreaCard
          title="Recebimento"
          query={query}
          formId="estrategia-recebimento-form"
          saving={mutation.isPending}
          onSubmit={handleSubmit}
      >
        <div className="field field--checkbox">
          <input
              id="recebimento-auto-confirmar"
              type="checkbox"
              checked={autoConfirmar}
              onChange={(e) => setAutoConfirmar(e.target.checked)}
          />
          <label className="field__label" htmlFor="recebimento-auto-confirmar">
            Auto-confirmar recebimentos
          </label>
        </div>
        <FieldError message={fieldErrors.autoConfirmar} />
        <div className="field field--checkbox">
          <input id="recebimento-coletor-ativo" type="checkbox" checked={ehArmazem || coletorAtivo}
              disabled={ehArmazem} onChange={(e) => setColetorAtivo(e.target.checked)}
              aria-describedby="recebimento-coletor-hint" />
          <label className="field__label" htmlFor="recebimento-coletor-ativo">Coletor virtual de recebimento</label>
        </div>
        <p id="recebimento-coletor-hint" className="field__hint">
          {ehArmazem
            ? 'O coletor fica sempre disponível no armazém.'
            : 'Ative para usar o coletor em Entrada e conferir os produtos por nota fiscal.'}
          {' '}Com o coletor ativo, as notas fiscais são salvas em rascunho para conferência.
        </p>
      </AreaCard>
  )
}

// ============================================================
// EXPEDICAO
// ============================================================
function ExpedicaoArea() {
  const { usuario } = useAuth()
  const ehArmazem = usuario?.armazemTipo === 'ARMAZEM'
  const query = useEstrategiaExpedicao()
  const mutation = useSalvarEstrategiaExpedicao()
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const salvar = useSalvarArea(mutation, setFieldErrors)

  const [observacoes, setObservacoes] = useState('')
  const [coletoresAtivos, setColetoresAtivos] = useState(false)
  const [checkoutAtivo, setCheckoutAtivo] = useState(false)

  useEffect(() => {
    if (query.data) {
      setObservacoes(query.data.observacoes ?? '')
      setColetoresAtivos(query.data.coletoresAtivos)
      setCheckoutAtivo(query.data.checkoutAtivo)
    }
  }, [query.data])

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    const body: EstrategiaExpedicaoDto = { observacoes, coletoresAtivos: ehArmazem || coletoresAtivos,
      checkoutAtivo: ehArmazem || checkoutAtivo }
    await salvar(body)
  }

  return (
      <AreaCard
          title="Expedição"
          query={query}
          formId="estrategia-expedicao-form"
          saving={mutation.isPending}
          onSubmit={handleSubmit}
      >
        <div className="field">
          <label className="field__label" htmlFor="expedicao-observacoes">
            Observacoes
          </label>
          <textarea
              id="expedicao-observacoes"
              className="field__input"
              rows={4}
              value={observacoes}
              aria-invalid={Boolean(fieldErrors.observacoes)}
              aria-describedby={
                fieldErrors.observacoes ? 'expedicao-observacoes-error' : undefined
              }
              onChange={(e) => setObservacoes(e.target.value)}
          />
          <FieldError id="expedicao-observacoes-error" message={fieldErrors.observacoes} />
        </div>
        <div className="field field--checkbox">
          <input id="expedicao-coletores-ativos" type="checkbox" checked={ehArmazem || coletoresAtivos}
              disabled={ehArmazem} onChange={(event) => setColetoresAtivos(event.target.checked)}
              aria-describedby="expedicao-coletores-dica" />
          <label className="field__label" htmlFor="expedicao-coletores-ativos">Coletores de separação e expedição</label>
        </div>
        <p id="expedicao-coletores-dica" className="field__hint">
          {ehArmazem ? 'No armazém, os dois coletores ficam sempre ativos.'
            : 'Ative para conferir por código de barras antes da expedição.'}
        </p>
        <div className="field field--checkbox">
          <input id="expedicao-checkout" type="checkbox" checked={ehArmazem || checkoutAtivo}
            disabled={ehArmazem} onChange={(evento) => setCheckoutAtivo(evento.target.checked)}
            aria-describedby="expedicao-checkout-dica" />
          <label className="field__label" htmlFor="expedicao-checkout">Checkout e conferência por volumes</label>
        </div>
        <p id="expedicao-checkout-dica" className="field__hint">
          {ehArmazem ? 'Obrigatório no armazém.' : 'Ao ativar, o pedido passa pela separação, pelo checkout e pela leitura dos volumes na expedição.'}
        </p>
      </AreaCard>
  )
}

export function EstrategiasPage() {
  return (
      <section className="page">
        <PageHeader title="Estratégias" icon={SlidersHorizontal} />

        <EstoqueArea />
        <PedidoArea />
        <RecebimentoArea />
        <ExpedicaoArea />
      </section>
  )
}
