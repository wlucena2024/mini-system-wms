import { useQuery } from '@tanstack/react-query'
import { ArrowDownUp, ArrowRight, Building2, CircleCheck, FlaskConical, History, Plus, ShieldCheck, Users } from 'lucide-react'
import { Link } from 'react-router-dom'
import { listarHistoricoAdmin } from '../api/admin'
import { ErrorState } from '../components/ErrorState'
import { PageHeader } from '../components/PageHeader'
import { Spinner } from '../components/Spinner'
import { useArmazens } from '../hooks/useArmazens'
import { classeSituacaoUnidade, nomeAcaoAdmin, rotulosUnidade, unidadePrecisaAtencao } from '../utils/admin'

const UNIDADES = '/admin/unidades'
const numeros = new Intl.NumberFormat('pt-BR')
const horario = new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short', timeStyle: 'short' })
const situacoes = [
  { id: 'ATIVO', nome: 'Ativas', cor: 'ativa' },
  { id: 'SUSPENSO', nome: 'Suspensas', cor: 'suspensa' },
  { id: 'INATIVO', nome: 'Inativas', cor: 'inativa' },
] as const

export function AdminVisaoGeralPage() {
  const unidades = useArmazens()
  const atividade = useQuery({ queryKey: ['admin', 'historico', undefined, undefined],
    queryFn: () => listarHistoricoAdmin(undefined, undefined) })
  const operacao = unidades.data?.filter((item) => !item.demonstracao) ?? []
  const demos = unidades.data?.filter((item) => item.demonstracao) ?? []
  const distribuicao = situacoes.map((situacao) => ({
    ...situacao, quantidade: operacao.filter((item) => item.status === situacao.id).length,
  }))
  const ativas = distribuicao[0].quantidade
  const contas = operacao.reduce((total, item) => total + item.totalUsuarios, 0)
  const atencao = operacao.filter(unidadePrecisaAtencao)
  const recentes = atividade.data?.eventos.slice(0, 6) ?? []
  const indicadores = [
    { titulo: 'Unidades de operação', valor: operacao.length, icon: Building2, tom: 'laranja', destino: UNIDADES + '?ambiente=operacao' },
    { titulo: 'Unidades ativas', valor: ativas, icon: CircleCheck, tom: 'verde', destino: UNIDADES + '?ambiente=operacao&status=ATIVO' },
    { titulo: 'Usuários nas unidades de operação', valor: contas, icon: Users, tom: 'azul', destino: UNIDADES + '?ambiente=operacao' },
    { titulo: 'Unidades de demonstração', valor: demos.length, icon: FlaskConical, tom: 'neutro', destino: UNIDADES + '?ambiente=demo' },
  ]

  return <section className="admin-page">
    <PageHeader title="Visão geral" icon={ShieldCheck} description="Acompanhe o acesso das unidades e as alterações administrativas." highlight>
      <Link className="btn btn--secondary" to="/admin/transferencias"><ArrowDownUp size={16} /> Gerenciar vínculos</Link>
      <Link className="btn btn--primary" to={UNIDADES + '?acao=nova'}><Plus size={18} /> Nova unidade</Link>
    </PageHeader>

    <div className="admin-metrics admin-overview__metrics" aria-label="Indicadores da administração">
      {indicadores.map(({ titulo, valor, icon: Icon, tom, destino }) => (
        <Link className={`admin-metric admin-summary-card admin-summary-card--${tom}`} to={destino} key={titulo}>
          <span className="admin-metric__icon"><Icon size={21} aria-hidden="true" /></span>
          <span className="admin-metric__label">{titulo}</span>
          <strong>{unidades.isSuccess ? numeros.format(valor) : '—'}</strong>
          <ArrowRight size={16} className="admin-summary-card__arrow" aria-hidden="true" />
        </Link>
      ))}
    </div>
    {unidades.isError && <ErrorState message="Não foi possível carregar os dados das unidades." onRetry={() => void unidades.refetch()} />}

    <div className="admin-overview__grid">
      <section className="panel admin-overview__panel" aria-labelledby="admin-situacao">
        <div className="admin-overview__head">
          <h2 id="admin-situacao">Situação das unidades</h2>
          <Link className="admin-inline-link" to={UNIDADES + '?ambiente=operacao'}>Ver unidades <ArrowRight size={16} /></Link>
        </div>
        {unidades.isPending && <Spinner label="Carregando unidades…" />}
        {unidades.isSuccess && (operacao.length > 0 ? <>
          <div className="admin-distribuicao" aria-hidden="true">
            {distribuicao.filter(({ quantidade }) => quantidade > 0).map(({ id, cor, quantidade }) => (
              <span className={`admin-distribuicao--${cor}`} key={id} style={{ flexGrow: quantidade }} />
            ))}
          </div>
          <ul className="admin-distribuicao__legenda">
            {distribuicao.map(({ id, nome, cor, quantidade }) => (
              <li key={id}><Link to={UNIDADES + '?ambiente=operacao&status=' + id}>
                <span className={`admin-distribuicao--${cor}`} aria-hidden="true" />
                <span>{nome}</span><strong>{numeros.format(quantidade)}</strong>
              </Link></li>
            ))}
          </ul>
        </> : <p>Nenhuma unidade de operação cadastrada.</p>)}
      </section>

      <section className="panel admin-overview__panel" aria-labelledby="admin-atencao">
        <div className="admin-overview__head"><h2 id="admin-atencao">Unidades que precisam de atenção</h2></div>
        {unidades.isPending && <Spinner label="Carregando unidades…" />}
        {unidades.isSuccess && (atencao.length > 0 ? <ul className="admin-overview__list">
          {atencao.slice(0, 4).map((item) => <li key={item.id}>
            <div>
              <Link className="admin-inline-link" to={UNIDADES + '?unidade=' + item.id}>{item.nomeFantasia ?? item.nome}</Link>
              <p>{item.status === 'SUSPENSO' ? item.motivoStatus || 'Acesso bloqueado' : 'Sem supervisor cadastrado'}</p>
            </div>
            {item.status === 'SUSPENSO' && <span className={classeSituacaoUnidade[item.status]}>{rotulosUnidade[item.status]}</span>}
          </li>)}
        </ul> : <p>Nenhuma unidade suspensa ou ativa sem supervisor.</p>)}
        {atencao.length > 4 && <Link className="admin-inline-link" to={UNIDADES + '?ambiente=operacao&atencao=1'}>
          Ver as {numeros.format(atencao.length)} unidades <ArrowRight size={16} />
        </Link>}
      </section>
    </div>

    <section className="panel admin-overview__panel" aria-labelledby="atividade-admin">
      <div className="admin-overview__head">
        <h2 id="atividade-admin">Atividade recente</h2>
        <Link className="admin-inline-link" to="/admin/historico">Abrir histórico <ArrowRight size={16} /></Link>
      </div>
      {atividade.isPending && <Spinner label="Carregando atividade…" />}
      {atividade.isError && <ErrorState message="Não foi possível carregar a atividade." onRetry={() => void atividade.refetch()} />}
      {atividade.isSuccess && (recentes.length > 0 ? <ul className="admin-overview__list admin-overview__activity">
        {recentes.map((evento) => <li key={evento.id}>
          <span className="admin-unit__icon"><History size={17} aria-hidden="true" /></span>
          <div>
            <strong>{nomeAcaoAdmin(evento.acao)}</strong>
            <p>{evento.armazemNome} · {evento.administradorNome}</p>
          </div>
          <time dateTime={evento.ocorridoEm}>{horario.format(new Date(evento.ocorridoEm))}</time>
        </li>)}
      </ul> : <p>Nenhuma atividade administrativa registrada.</p>)}
    </section>
  </section>
}
