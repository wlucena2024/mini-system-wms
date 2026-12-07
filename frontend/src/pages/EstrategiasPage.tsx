import { ArrowDownToLine, ArrowRight, Boxes, ChevronDown, ClipboardList, History, LockKeyhole, Save, ScanBarcode, SlidersHorizontal, Truck, Warehouse } from 'lucide-react'
import type { LucideIcon } from 'lucide-react'
import { useEffect, useState } from 'react'
import type { FormEvent, ReactNode } from 'react'
import type { UseMutationResult, UseQueryResult } from '@tanstack/react-query'
import { useQuery } from '@tanstack/react-query'
import { temPermissaoTela } from '../auth/permissoesTelas'
import { ApiError, get } from '../api/client'
import { useAuth } from '../auth/AuthContext'
import type {
  EstrategiaEstoqueDto,
  EstrategiaPedidoDto,
  ModoBaixa,
  Violation,
} from '../api/types'
import { Button } from '../components/Button'
import { ErrorState } from '../components/ErrorState'
import { EstrategiaRastreio } from '../components/EstrategiaRastreio'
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
import './EstrategiasPage.css'

const SECOES = {
  estoque: { title: 'Estoque', icon: Boxes, description: 'Limites e alertas de estoque baixo.' },
  pedidos: { title: 'Pedidos', icon: ClipboardList, description: 'Movimentação do estoque e numeração das séries.' },
  recebimento: { title: 'Recebimento', icon: ArrowDownToLine, description: 'Conferência de mercadorias na entrada.' },
  expedicao: { title: 'Expedição', icon: Truck, description: 'Etapas de saída dos pedidos.' },
  historico: { title: 'Histórico', icon: History, description: 'Alterações registradas para esta unidade.' },
} satisfies Record<string, { title: string; icon: LucideIcon; description: string }>

type Secao = keyof typeof SECOES

function TituloSecao({ secao }: { secao: Secao }) {
  const { title, description, icon: Icon } = SECOES[secao]
  return (
    <header className="estrategias-card__header">
      <span className="estrategias-icon"><Icon size={20} aria-hidden="true" /></span>
      <div><h2>{title}</h2><p>{description}</p></div>
    </header>
  )
}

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
  secao: Exclude<Secao, 'historico'>
  query: UseQueryResult<T>
  formId: string
  saving: boolean
  fixa?: boolean
  onSubmit: (event: FormEvent) => void
  children: ReactNode
}) {
  const { secao, query, formId, saving, fixa, onSubmit, children } = props
  const { usuario } = useAuth()
  const podeEditar = temPermissaoTela(usuario, 'ESTRATEGIAS_EDITAR')
  return (
      <section className="estrategias-card" aria-label={SECOES[secao].title}>
        <TituloSecao secao={secao} />
        <div className="estrategias-card__body">
          {query.isLoading && <Spinner label="Carregando estratégia..." />}
          {query.isError && <ErrorState message="Não foi possível carregar a estratégia." onRetry={() => query.refetch()} />}
          {query.isSuccess && (fixa ? <div className="form">{children}</div> : (
            <form id={formId} className="estrategias-form" onSubmit={onSubmit} noValidate>
              <fieldset className="estrategias-campos" disabled={!podeEditar || saving}>{children}</fieldset>
              {podeEditar && <div className="estrategias-card__actions">
                <Button type="submit" variant="primary" loading={saving} iconLeft={<Save size={16} aria-hidden="true" />}>
                  {saving ? 'Salvando…' : 'Salvar alterações'}
                </Button>
              </div>}
            </form>
          ))}
        </div>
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
      showToast('Estratégia salva.', 'success')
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
      showToast('Não foi possível salvar a estratégia.', 'error')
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
          secao="estoque"
          query={query}
          formId="estrategia-estoque-form"
          saving={mutation.isPending}
          onSubmit={handleSubmit}
      >
        <div className="field">
          <label className="field__label" htmlFor="estoque-minimo-padrao">
            Estoque mínimo padrão
          </label>
          <input
              id="estoque-minimo-padrao"
              className="field__input"
              type="number"
              min={0}
              value={estoqueMinimoPadrao}
              aria-invalid={Boolean(fieldErrors.estoqueMinimoPadrao)}
              aria-describedby={
                fieldErrors.estoqueMinimoPadrao ? 'estoque-minimo-ajuda estoque-minimo-padrao-error' : 'estoque-minimo-ajuda'
              }
              onChange={(e) => setEstoqueMinimoPadrao(e.target.value)}
          />
          <FieldError
              id="estoque-minimo-padrao-error"
              message={fieldErrors.estoqueMinimoPadrao}
          />
          <p className="field__hint" id="estoque-minimo-ajuda">Usado quando o produto é salvo com o campo de mínimo em branco.</p>
        </div>

        <label className="estrategias-switch">
          <span><strong>Alertas de estoque baixo</strong><small>Avisa quando o saldo disponível atinge o mínimo do produto ou fica abaixo dele.</small></span>
          <input
              type="checkbox"
              role="switch"
              aria-label="Alertas de estoque baixo"
              checked={alertaBaixoEstoqueAtivo}
              onChange={(e) => setAlertaBaixoEstoqueAtivo(e.target.checked)}
          />
          <span className="estrategias-switch__track" aria-hidden="true" />
        </label>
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
  const { usuario } = useAuth()
  const armazem = usuario?.armazemTipo === 'ARMAZEM'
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
  const [prazoExpedicao, setPrazoExpedicao] = useState('')

  useEffect(() => {
    if (query.data) {
      setModoBaixa(query.data.modoBaixa)
      setPrefixoFisico(query.data.prefixoFisico)
      setPrefixoVirtual(query.data.prefixoVirtual)
      setNumeroInicialFisico(String(query.data.numeroInicialFisico))
      setNumeroInicialVirtual(String(query.data.numeroInicialVirtual))
      setIncremento(String(query.data.incremento))
      setPrazoExpedicao(String(query.data.prazoExpedicaoDashboard ?? 2))
    }
  }, [query.data])

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    const errors: Record<string, string> = {}

    const inicialFisico = Number(numeroInicialFisico)
    const inicialVirtual = Number(numeroInicialVirtual)
    const incr = Number(incremento)

    if (numeroInicialFisico.trim() === '' || Number.isNaN(inicialFisico) || inicialFisico <= 0) {
      errors.numeroInicialFisico = 'Informe um valor maior que zero.'
    }
    if (numeroInicialVirtual.trim() === '' || Number.isNaN(inicialVirtual) || inicialVirtual <= 0) {
      errors.numeroInicialVirtual = 'Informe um valor maior que zero.'
    }
    if (incremento.trim() === '' || Number.isNaN(incr) || incr <= 0) {
      errors.incremento = 'Informe um valor maior que zero.'
    }
    if (Object.keys(errors).length > 0) {
      setFieldErrors(errors)
      return
    }

    const body: EstrategiaPedidoDto = {
      modoBaixa: armazem ? 'RESERVA' : modoBaixa,
      prefixoFisico: prefixoFisico.trim(),
      prefixoVirtual: prefixoVirtual.trim(),
      numeroInicialFisico: inicialFisico,
      numeroInicialVirtual: inicialVirtual,
      incremento: incr,
      prazoExpedicaoDashboard: Number(prazoExpedicao),
      numeracaoAutomaticaAtiva: true,
    }
    await salvar(body)
  }

  return (
      <AreaCard
          secao="pedidos"
          query={query}
          formId="estrategia-pedido-form"
          saving={mutation.isPending}
          onSubmit={handleSubmit}
      >
        <div className="field">
          <label className="field__label" htmlFor="pedido-prazo-dashboard">Prazo de expedição em dias corridos</label>
          <input id="pedido-prazo-dashboard" className="field__input" type="number" min={1} max={365} required
            value={prazoExpedicao} onChange={(e) => setPrazoExpedicao(e.target.value)}
            aria-invalid={Boolean(fieldErrors.prazoExpedicaoDashboard)} aria-describedby="pedido-prazo-dashboard-ajuda" />
          <p className="field__hint" id="pedido-prazo-dashboard-ajuda">
            O dashboard sinaliza os pedidos em aberto a partir do dia seguinte ao vencimento.
          </p>
          <FieldError message={fieldErrors.prazoExpedicaoDashboard} />
        </div>
        {armazem ? (
          <RegraFixa title="Reserva obrigatória" description="O estoque fica reservado até a expedição." />
        ) : <div className="field">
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
        </div>}

        <div className="estrategias-series">
          <h3>Numeração automática</h3>
        <div className="field">
          <label className="field__label" htmlFor="pedido-prefixo-fisico">
            Prefixo físico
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
            Número inicial físico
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
            Número inicial virtual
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
            Incremento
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

        </div>
      </AreaCard>
  )
}

function RegraFixa({ title, description }: { title: string; description: string }) {
  return (
    <div className="estrategias-regra">
      <LockKeyhole size={19} aria-hidden="true" />
      <div><strong>{title}</strong><p>{description}</p></div>
    </div>
  )
}

function OpcaoFluxo({ name, label, description, checked, onChange }: {
  name: string
  label: string
  description: string
  checked: boolean
  onChange: () => void
}) {
  return (
    <label className="estrategias-opcao">
      <input type="radio" name={name} checked={checked} onChange={onChange} />
      <span><strong>{label}</strong><small>{description}</small></span>
    </label>
  )
}

// ============================================================
// RECEBIMENTO
// ============================================================
function RecebimentoArea() {
  const { usuario } = useAuth()
  const armazem = usuario?.armazemTipo === 'ARMAZEM'
  const query = useEstrategiaRecebimento()
  const mutation = useSalvarEstrategiaRecebimento()
  const [, erros] = useState<Record<string, string>>({})
  const salvar = useSalvarArea(mutation, erros)
  const [coletor, setColetor] = useState(false)
  useEffect(() => { if (query.data) setColetor(!!query.data.coletorAtivo) }, [query.data])
  return <AreaCard secao="recebimento" query={query} formId="estrategia-recebimento-form" saving={mutation.isPending}
    fixa={armazem} onSubmit={(evento) => { evento.preventDefault(); void salvar({ autoConfirmar: false, coletorAtivo: coletor }) }}>
    {armazem ? <RegraFixa title="Coletor obrigatório" description="A nota fiscal é conferida no coletor antes da entrada no estoque." />
      : <div className="estrategias-opcoes" role="radiogroup" aria-label="Modo de conferência">
        <OpcaoFluxo name="modo-recebimento" label="Conferência manual" description="Confirme diretamente no recebimento."
          checked={!coletor} onChange={() => setColetor(false)} />
        <OpcaoFluxo name="modo-recebimento" label="Conferência pelo coletor" description="Leia os itens da nota antes de confirmar a entrada."
          checked={coletor} onChange={() => setColetor(true)} />
      </div>}
    {(armazem || coletor) && <p className="field__hint">Entradas sem nota exigem aprovação do supervisor.</p>}
  </AreaCard>
}

const FLUXOS = {
  BALCAO: { label: 'Balcão', description: 'Saída sem conferência pelo coletor.', etapas: ['Expedição'] },
  CONFERENCIA_ITEM: { label: 'Conferência por item', description: 'Confira os produtos separados antes da saída.', etapas: ['Separação', 'Conferência dos produtos', 'Expedição'] },
  CHECKOUT_VOLUMES: { label: 'Checkout por volumes', description: 'Agrupe os itens em volumes e confira as etiquetas.', etapas: ['Separação', 'Checkout por volumes', 'Leitura das etiquetas', 'Expedição'] },
}

function EtapasFluxo({ fluxo }: { fluxo: keyof typeof FLUXOS }) {
  return (
    <ol className="estrategias-fluxo" aria-label="Etapas da expedição">
      {FLUXOS[fluxo].etapas.map((etapa, indice) => <li key={etapa}>
        {indice > 0 && <ArrowRight size={14} aria-hidden="true" />}
        <span>{etapa}</span>
      </li>)}
    </ol>
  )
}

function ExpedicaoArea() {
  const { usuario } = useAuth()
  const armazem = usuario?.armazemTipo === 'ARMAZEM'
  const query = useEstrategiaExpedicao()
  const mutation = useSalvarEstrategiaExpedicao()
  const [, erros] = useState<Record<string, string>>({})
  const salvar = useSalvarArea(mutation, erros)
  const [selecionado, setSelecionado] = useState<keyof typeof FLUXOS>('BALCAO')
  useEffect(() => { if (query.data?.fluxoSaida) setSelecionado(query.data.fluxoSaida) }, [query.data])
  const fluxo = armazem ? 'CHECKOUT_VOLUMES' : selecionado
  return <AreaCard secao="expedicao" query={query} formId="estrategia-expedicao-form" saving={mutation.isPending} fixa={armazem}
    onSubmit={(evento) => { evento.preventDefault(); void salvar({ observacoes: query.data?.observacoes ?? '',
      fluxoSaida: fluxo, coletoresAtivos: fluxo !== 'BALCAO', checkoutAtivo: fluxo === 'CHECKOUT_VOLUMES' }) }}>
    {armazem ? <RegraFixa title="Checkout por volumes obrigatório" description="As etiquetas dos volumes precisam ser lidas antes da expedição." />
      : <div className="estrategias-opcoes" role="radiogroup" aria-label="Fluxo padrão da unidade">
        {(Object.keys(FLUXOS) as (keyof typeof FLUXOS)[])
          .map((id) => (
            <OpcaoFluxo key={id} name="fluxo-expedicao" label={FLUXOS[id].label} description={FLUXOS[id].description}
              checked={fluxo === id} onChange={() => setSelecionado(id)} />
          ))}
      </div>}
    <EtapasFluxo fluxo={fluxo} />
  </AreaCard>
}

interface Alteracao { id: number; area: string; ator: string; quando: string; anterior: Record<string, unknown>; atual: Record<string, unknown> }

const AREAS_HISTORICO: Record<string, string> = {
  ESTOQUE: 'Estoque', PEDIDO: 'Pedidos', RECEBIMENTO: 'Recebimento', EXPEDICAO: 'Expedição',
}

const CAMPOS_HISTORICO: Record<string, string> = {
  alertaBaixoEstoqueAtivo: 'Alertas de estoque baixo', estoqueMinimoPadrao: 'Estoque mínimo padrão',
  modoBaixa: 'Movimentação de estoque', fluxoSaida: 'Fluxo de saída', coletorAtivo: 'Coletor de recebimento',
  coletoresAtivos: 'Coletores de saída', checkoutAtivo: 'Checkout', autoConfirmar: 'Confirmação automática',
  prefixoFisico: 'Prefixo físico', prefixoVirtual: 'Prefixo virtual', incremento: 'Incremento',
  numeroInicialFisico: 'Número inicial físico', numeroInicialVirtual: 'Número inicial virtual',
  numeracaoAutomaticaAtiva: 'Numeração automática', diasSemanaDashboard: 'Dias da janela do dashboard', prazoExpedicaoDashboard: 'Prazo de expedição',
  observacoes: 'Observações',
}

const VALORES_HISTORICO: Record<string, string> = {
  BALCAO: 'Balcão', CONFERENCIA_ITEM: 'Conferência por item', CHECKOUT_VOLUMES: 'Checkout por volumes',
  RESERVA: 'Reserva', BAIXA_DIRETA: 'Baixa direta', true: 'Ativo', false: 'Inativo',
}

function formatarValorHistorico(valor: unknown) {
  const texto = String(valor ?? '')
  return VALORES_HISTORICO[texto] ?? (texto || '—')
}

function HistoricoEstrategias() {
  const historico = useQuery({ queryKey: ['estrategias', 'historico'], queryFn: () => get<Alteracao[]>('/estrategias/historico') })
  return <section className="estrategias-card" aria-label="Histórico">
    <TituloSecao secao="historico" />
    <div className="estrategias-card__body">
      {historico.isLoading && <Spinner label="Carregando histórico..." />}
      {historico.isError && <ErrorState message={historico.error.message} onRetry={() => historico.refetch()} />}
      {historico.data?.length === 0 && <div className="estrategias-historico-vazio">
        <History size={24} aria-hidden="true" />
        <p>Nenhuma alteração registrada.</p>
      </div>}
      {historico.data?.map((evento) => <details className="estrategias-evento" key={evento.id}>
        <summary>
          <span><strong>{AREAS_HISTORICO[evento.area] ?? evento.area}</strong><small>{evento.ator}</small></span>
          <time dateTime={evento.quando}>{new Date(evento.quando).toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' })}</time>
          <ChevronDown size={16} aria-hidden="true" />
        </summary>
        <ul>{Object.entries(evento.atual).filter(([campo, valor]) => evento.anterior[campo] !== valor).map(([campo, valor]) =>
          <li key={campo}>
            <span>{CAMPOS_HISTORICO[campo] ?? campo}</span>
            <span>{formatarValorHistorico(evento.anterior[campo])}<ArrowRight size={14} aria-label="mudou para" /><strong>{formatarValorHistorico(valor)}</strong></span>
          </li>)}</ul>
      </details>)}
    </div>
  </section>
}

function ResumoOperacao({ armazem }: { armazem: boolean }) {
  const pedido = useEstrategiaPedido()
  const recebimento = useEstrategiaRecebimento()
  const expedicao = useEstrategiaExpedicao()
  const fluxo = expedicao.data?.fluxoSaida
  const regras = [
    { icon: ClipboardList, label: 'Estoque no pedido', value: armazem ? 'Reserva obrigatória' : MODO_BAIXA_OPTIONS.find((modo) => modo.value === pedido.data?.modoBaixa)?.label },
    { icon: ScanBarcode, label: 'Recebimento', value: armazem ? 'Coletor obrigatório' : recebimento.data && (recebimento.data.coletorAtivo ? 'Pelo coletor' : 'Conferência manual') },
    { icon: Truck, label: 'Expedição', value: armazem ? 'Checkout por volumes' : fluxo && FLUXOS[fluxo].label },
  ]
  return <dl className="estrategias-resumo" aria-label="Regras operacionais vigentes">
    {regras.map(({ icon: Icon, label, value }) => <div key={label}>
      <dt><Icon size={19} aria-hidden="true" />{label}</dt>
      <dd>{value ?? '—'}</dd>
    </div>)}
  </dl>
}

export function EstrategiasPage() {
  const { usuario } = useAuth()
  const armazem = usuario?.armazemTipo === 'ARMAZEM'
  const podeEditar = temPermissaoTela(usuario, 'ESTRATEGIAS_EDITAR')
  const [secao, setSecao] = useState<Secao>('estoque')
  const areas = { estoque: EstoqueArea, pedidos: PedidoArea, recebimento: RecebimentoArea, expedicao: ExpedicaoArea, historico: HistoricoEstrategias }
  return (
      <section className="page estrategias-page">
        <header className="estrategias-hero">
          <div className="estrategias-hero__titulo">
            <span className="estrategias-hero__icone"><SlidersHorizontal size={26} aria-hidden="true" /></span>
            <div>
              <h1>Estratégias</h1>
              <p>Regras de estoque, pedidos e fluxos da unidade.</p>
            </div>
          </div>
          <div className="estrategias-hero__unidade">
            <Warehouse size={19} aria-hidden="true" />
            <div><span>{armazem ? 'Armazém' : 'Loja'}</span><strong>{usuario?.armazemNome || 'Minha unidade'}</strong></div>
          </div>
        </header>

        <ResumoOperacao armazem={armazem} />
        <div className="estrategias-workspace">
          <nav className="estrategias-nav" aria-label="Seções de estratégias">
            {(Object.keys(SECOES) as Secao[]).map((id) => {
              const { title, icon: Icon } = SECOES[id]
              return <button key={id} type="button" aria-pressed={secao === id}
                aria-controls={'estrategias-' + id} onClick={() => setSecao(id)}>
                <Icon size={18} aria-hidden="true" /><span>{title}</span>
              </button>
            })}
          </nav>
          <div className="estrategias-conteudo">
            {!podeEditar && <p className="estrategias-aviso">
              <LockKeyhole size={16} aria-hidden="true" />
              <span>Modo de consulta. O supervisor titular pode liberar <strong>Alterar estratégias</strong> em Segurança › Usuários.</span>
            </p>}
            {(Object.keys(areas) as Secao[]).map((id) => {
              const Area = areas[id]
              return <div key={id} id={'estrategias-' + id} hidden={secao !== id}>
                <Area />
                {id === 'expedicao' && secao === id && <EstrategiaRastreio />}
              </div>
            })}
            {(secao === 'recebimento' || secao === 'expedicao') && !armazem &&
              <p className="estrategias-nota">Alterações de fluxo valem para documentos novos.</p>}
          </div>
        </div>
      </section>
  )
}
