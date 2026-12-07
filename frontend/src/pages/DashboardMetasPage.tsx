import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowUpRight, ChartNoAxesColumnIncreasing, CircleCheck, LockKeyhole, Percent, Target } from 'lucide-react'
import { Bar, BarChart, CartesianGrid, Legend, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { get, put } from '../api/client'
import { Button } from '../components/Button'
import { ErrorState } from '../components/ErrorState'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { Spinner } from '../components/Spinner'
import '../styles/dashboard-metas.css'

const areas = {
  PEDIDOS: { nome: 'Pedidos', indicador: 'Pedidos registrados', unidade: 'pedidos' },
  RECEBIMENTO: { nome: 'Recebimento', indicador: 'Recebimentos confirmados', unidade: 'recebimentos' },
  SEPARACAO: { nome: 'Separação', indicador: 'Separações concluídas', unidade: 'pedidos' },
  CONFERENCIA: { nome: 'Conferência', indicador: 'Conferências concluídas', unidade: 'pedidos' },
  EXPEDICAO: { nome: 'Expedição', indicador: 'Expedições confirmadas', unidade: 'expedições' },
  ESTOQUE: { nome: 'Estoque', indicador: 'Contagens de inventário aprovadas', unidade: 'contagens' },
  TRANSPORTE: { nome: 'Transporte', indicador: 'Cargas entregues', unidade: 'cargas' },
  FINANCEIRO: { nome: 'Financeiro', indicador: 'Valor vendido', unidade: 'R$' },
} as const

type Area = keyof typeof areas
interface Meta {
  objetivo: number
  versao: number
  alteradaPor: string
}
interface Painel {
  area: Area
  mes: string
  ate: string
  podeEditar: boolean
  meta: Meta | null
  realizado: number
  dias: { data: string; realizado: number }[]
  podeFechar: boolean
  fechamento: { registradoEm: string; registradoPor: string; justificativa: string | null } | null
  comparacao: { mes: string; objetivo: number; realizado: number }[]
}
type Edicao = Pick<Painel, 'area' | 'mes' | 'meta'>

const BASE = '/dashboard/metas'
const numero = new Intl.NumberFormat('pt-BR', { maximumFractionDigits: 0 })
const moeda = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' })
const compacto = new Intl.NumberFormat('pt-BR', { notation: 'compact', maximumFractionDigits: 1 })
const percentual = new Intl.NumberFormat('pt-BR', { style: 'percent', maximumFractionDigits: 1 })

function formatar(valor: number | null, area: Area) {
  return valor === null ? '—' : (area === 'FINANCEIRO' ? moeda : numero).format(valor)
}

function progressoPorPeriodo(painel: Painel) {
  const totalDias = new Date(`${painel.mes}-01T00:00:00Z`)
  totalDias.setUTCMonth(totalDias.getUTCMonth() + 1, 0)
  const diasNoMes = totalDias.getUTCDate()
  const escala = painel.area === 'FINANCEIRO' ? 100 : 1
  const meta = painel.meta?.objetivo ?? null
  return Array.from({ length: Math.ceil(diasNoMes / 7) }, (_, indice) => {
    const primeiro = indice * 7 + 1
    const ultimo = Math.min(primeiro + 6, diasNoMes)
    const iniciar = `${painel.mes}-${String(primeiro).padStart(2, '0')}`
    const encerrar = `${painel.mes}-${String(ultimo).padStart(2, '0')}`
    const realizado = iniciar > painel.ate ? null : painel.dias
      .filter(({ data }) => data >= iniciar && data <= encerrar)
      .reduce((total, dia) => total + dia.realizado, 0)
    const planejado = meta === null ? null
      : (Math.round(meta * escala * ultimo / diasNoMes) - Math.round(meta * escala * (primeiro - 1) / diasNoMes)) / escala
    return { periodo: `${primeiro}–${ultimo}`, realizado, planejado }
  })
}

function VisaoMeta({ painel }: { painel: Painel }) {
  const objetivo = painel.meta?.objetivo ?? null
  const proporcao = objetivo === null ? null : painel.realizado / objetivo
  const falta = objetivo === null ? null : Math.max(0, objetivo - painel.realizado)
  const periodos = progressoPorPeriodo(painel)
  const indicadores = [
    { titulo: 'Realizado', valor: formatar(painel.realizado, painel.area), icon: ChartNoAxesColumnIncreasing, tom: 'azul' },
    { titulo: 'Meta do mês', valor: formatar(objetivo, painel.area), icon: Target, tom: 'laranja' },
    { titulo: 'Falta para atingir', valor: formatar(falta, painel.area), icon: ArrowUpRight, tom: 'amarelo' },
    { titulo: 'Cumprimento', valor: proporcao === null ? '—' : percentual.format(proporcao), icon: Percent, tom: 'verde' },
  ]

  return <>
    {painel.fechamento && <section className="panel">
      <h2 className="panel__title"><LockKeyhole size={18} /> Mês fechado</h2>
      <p>Resultado registrado por {painel.fechamento.registradoPor} em {new Date(painel.fechamento.registradoEm).toLocaleString('pt-BR')}.</p>
      {painel.fechamento.justificativa && <p><strong>Justificativa</strong> · {painel.fechamento.justificativa}</p>}
    </section>}
    <div className="metas-grade">
    <div className="metas-pilha">
      <section className="panel metas-card" aria-labelledby="evolucao-metas">
        <div className="metas-card__cabecalho">
          <h2 id="evolucao-metas">Evolução no mês</h2>
          <p className="field__hint">{areas[painel.area].indicador} por faixa de dias</p>
        </div>
        <div className="metas-grafico">
          <ResponsiveContainer width="100%" height="100%">
            <BarChart data={periodos} margin={{ top: 18, right: 12, left: 0, bottom: 6 }}>
              <CartesianGrid stroke="var(--color-border)" vertical={false} />
              <XAxis dataKey="periodo" tickLine={false} stroke="var(--color-text-secondary)" fontSize={12} />
              <YAxis allowDecimals={painel.area === 'FINANCEIRO'} width={45} tickLine={false} axisLine={false}
                stroke="var(--color-text-secondary)" fontSize={12} tickFormatter={(valor: number) => compacto.format(valor)} />
              <Tooltip cursor={{ fill: 'var(--color-surface-sunken)' }}
                contentStyle={{ background: 'var(--color-surface)', color: 'var(--color-text)', borderColor: 'var(--color-border)' }}
                formatter={(valor) => formatar(typeof valor === 'number' ? valor : null, painel.area)}
                labelFormatter={(rotulo) => `Dias ${rotulo}`} />
              <Legend />
              <Bar dataKey="realizado" name="Realizado" fill="var(--color-accent)" radius={[4, 4, 0, 0]} maxBarSize={34} />
              {objetivo !== null && <Bar dataKey="planejado" name="Ritmo planejado" fill="var(--color-chart-navy)"
                radius={[4, 4, 0, 0]} maxBarSize={34} />}
            </BarChart>
          </ResponsiveContainer>
        </div>
      </section>
      <section className="panel metas-card" aria-labelledby="detalhes-metas">
        <div className="metas-card__cabecalho"><h2 id="detalhes-metas">Resultados por faixa de dias</h2></div>
        <table className="table metas-tabela">
          <thead><tr><th>Dias</th><th>Realizado</th><th>Ritmo planejado</th></tr></thead>
          <tbody>{periodos.map((faixa) => (
            <tr key={faixa.periodo}>
              <th scope="row">{faixa.periodo}</th>
              <td>{formatar(faixa.realizado, painel.area)}</td>
              <td>{formatar(faixa.planejado, painel.area)}</td>
            </tr>
          ))}</tbody>
        </table>
      </section>
    </div>
    <div className="metas-pilha">
      <section className="metas-indicadores" aria-label="Indicadores da meta">
        {indicadores.map(({ titulo, valor, icon: Icon, tom }) => (
          <article className={`stat-card metas-indicador metas-indicador--${tom}`} key={titulo}>
            <span className="stat-card__icon"><Icon size={17} aria-hidden="true" /></span>
            <span className="stat-card__label">{titulo}</span>
            <strong className="stat-card__value">{valor}</strong>
          </article>
        ))}
      </section>
      <section className="panel metas-card metas-cumprimento">
        <div className="metas-cumprimento__anel" aria-hidden="true"
          style={{ background: `conic-gradient(var(--color-accent) ${Math.min(100, (proporcao ?? 0) * 100)}%, var(--color-surface-sunken) 0)` }}>
          <CircleCheck size={24} />
        </div>
        <div>
          <h2>{proporcao === null ? 'Meta ainda não definida' : proporcao >= 1 ? 'Meta atingida'
            : painel.fechamento ? 'Resultado abaixo da meta' : 'Meta em aberto'}</h2>
          <p className="field__hint">{painel.meta
            ? `Última alteração por ${painel.meta.alteradaPor}`
            : 'O resultado do período já pode ser consultado.'}</p>
        </div>
      </section>
    </div>
    </div>
    {painel.comparacao?.length > 0 && <section className="panel">
      <h2 className="panel__title">Últimos meses fechados</h2>
      <div className="table-wrapper">
        <table className="table metas-tabela">
          <thead><tr><th>Mês</th><th>Realizado</th><th>Meta</th><th>Cumprimento</th></tr></thead>
          <tbody>{painel.comparacao.map((item) => <tr key={item.mes}>
            <th scope="row">{item.mes.split('-').reverse().join('/')}</th>
            <td>{formatar(item.realizado, painel.area)}</td><td>{formatar(item.objetivo, painel.area)}</td>
            <td>{percentual.format(item.realizado / item.objetivo)}</td>
          </tr>)}</tbody>
        </table>
      </div>
    </section>}
  </>
}

export function DashboardMetasPage() {
  const [area, setArea] = useState<Area>('PEDIDOS')
  const [mes, setMes] = useState('')
  const [editando, setEditando] = useState<Edicao | null>(null)
  const [fechando, setFechando] = useState<Painel | null>(null)
  const cache = useQueryClient()
  const painel = useQuery({
    queryKey: ['dashboard', 'metas', area, mes],
    queryFn: () => get<Painel>(`${BASE}/${area}`, { mes: mes || undefined }),
    refetchInterval: 30_000,
  })
  const salvar = useMutation({
    mutationFn: ({ edicao, objetivo }: { edicao: Edicao; objetivo: number }) =>
      put<Painel>(`${BASE}/${edicao.area}`, { objetivo, versao: edicao.meta?.versao ?? 0 }, { mes: edicao.mes }),
    onSuccess: (dados) => {
      atualizar(dados)
      setEditando(null)
    },
    onError: () => cache.invalidateQueries({ queryKey: ['dashboard', 'metas'] }),
  })
  const fechar = useMutation({
    mutationFn: ({ periodo, justificativa }: { periodo: Painel; justificativa: string }) =>
      put<Painel>(`${BASE}/${periodo.area}/fechamento`, { versao: periodo.meta?.versao, justificativa }, { mes: periodo.mes }),
    onSuccess: (dados) => {
      atualizar(dados)
      setFechando(null)
      void cache.invalidateQueries({ queryKey: ['dashboard', 'metas', dados.area] })
    },
    onError: () => cache.invalidateQueries({ queryKey: ['dashboard', 'metas'] }),
  })

  function atualizar(dados: Painel) {
    cache.setQueryData(['dashboard', 'metas', dados.area, dados.mes], dados)
    if (!mes) cache.setQueryData(['dashboard', 'metas', dados.area, ''], dados)
  }

  const moedaNaEdicao = editando?.area === 'FINANCEIRO'
  const justificativaObrigatoria = !!fechando?.meta && fechando.realizado < fechando.meta.objetivo

  return <section className="page metas-page">
    <PageHeader title="Metas por área" icon={Target} description="Acompanhe os resultados da unidade e o cumprimento das metas mensais." highlight>
      <label className="field metas-mes">
        <span className="field__label">Mês de referência</span>
        <input className="field__input" type="month" min="0001-01" max="9999-12" value={mes || painel.data?.mes || ''}
          onChange={(evento) => setMes(evento.target.value)} />
      </label>
      {painel.data?.podeEditar && <Button iconLeft={<Target size={17} />} onClick={() => {
        salvar.reset()
        setEditando(painel.data)
      }}>{painel.data.meta ? 'Alterar meta' : 'Definir meta'}</Button>}
      {painel.data?.podeFechar && <Button variant="secondary" iconLeft={<LockKeyhole size={17} />} onClick={() => {
        fechar.reset()
        setFechando(painel.data)
      }}>Fechar mês</Button>}
    </PageHeader>
    <nav className="metas-areas" aria-label="Áreas com metas">
      {(Object.keys(areas) as Area[]).map((chave) => (
        <button key={chave} type="button" aria-pressed={area === chave} onClick={() => setArea(chave)}>
          {areas[chave].nome}
        </button>
      ))}
    </nav>
    {painel.isPending && <Spinner label="Carregando metas…" />}
    {painel.error && <ErrorState message={painel.error.message} onRetry={() => void painel.refetch()} />}
    {painel.data && <VisaoMeta painel={painel.data} />}
    <Modal open={editando !== null} title={editando?.meta ? 'Alterar meta' : 'Definir meta'}
      onClose={() => { if (!salvar.isPending) setEditando(null) }}>
      {editando && <form className="form" onSubmit={(evento) => {
        evento.preventDefault()
        const objetivo = Number(new FormData(evento.currentTarget).get('objetivo'))
        salvar.mutate({ edicao: editando, objetivo })
      }}>
        <p>{areas[editando.area].indicador} · {editando.mes.split('-').reverse().join('/')}</p>
        <label className="field">
          <span className="field__label">Objetivo mensal ({areas[editando.area].unidade})</span>
          <input name="objetivo" type="number" className="field__input" required
            min={moedaNaEdicao ? 0.01 : 1} max={moedaNaEdicao ? 999999999999.99 : 999999999999}
            step={moedaNaEdicao ? 0.01 : 1} defaultValue={editando.meta?.objetivo} />
        </label>
        {salvar.error && <p role="alert" className="field-error">{salvar.error.message}</p>}
        <div className="filters__actions">
          <Button type="submit" loading={salvar.isPending}>Salvar meta</Button>
        </div>
      </form>}
    </Modal>
    <Modal open={fechando !== null} title="Fechar resultado do mês"
      onClose={() => { if (!fechar.isPending) setFechando(null) }}>
      {fechando && <form className="form" onSubmit={(evento) => {
        evento.preventDefault()
        fechar.mutate({ periodo: fechando, justificativa: String(new FormData(evento.currentTarget).get('justificativa')).trim() })
      }}>
        <p>{areas[fechando.area].nome} · {fechando.mes.split('-').reverse().join('/')}</p>
        <p>Ao fechar, o PonteWMS guarda a meta e o resultado atual como histórico definitivo do mês.</p>
        <label className="field">
          <span className="field__label">{justificativaObrigatoria ? 'Justificativa do resultado' : 'Observação (opcional)'}</span>
          <textarea name="justificativa" className="field__input" required={justificativaObrigatoria} maxLength={1000} rows={4} />
        </label>
        {fechar.error && <p role="alert" className="field-error">{fechar.error.message}</p>}
        <div className="filters__actions"><Button type="submit" loading={fechar.isPending}>Confirmar fechamento</Button></div>
      </form>}
    </Modal>
  </section>
}
