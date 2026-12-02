import { Activity, Boxes, ClipboardCheck, ClipboardList, Clock3, PackageCheck, ScanBarcode, Truck } from 'lucide-react'
import { useState } from 'react'
import { Button } from '../components/Button'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { CartaoIndicador, formatarQuantidade } from '../components/IndicadoresDashboard'
import { PageHeader } from '../components/PageHeader'
import { PeriodoDashboard } from '../components/PeriodoDashboard'
import type { PeriodoSelecionado } from '../components/PeriodoDashboard'
import { Spinner } from '../components/Spinner'
import { useDesempenhoOperacional } from '../hooks/useDashboard'
import type { EtapaOperacional } from '../hooks/useDashboard'

const etapas = [
  { id: 'SEPARACAO', titulo: 'Separação', documentos: 'Pedidos separados', icon: ScanBarcode, ranking: 'separador' },
  { id: 'CONFERENCIA', titulo: 'Conferência', documentos: 'Pedidos conferidos', icon: ClipboardCheck, ranking: 'conferente' },
  { id: 'RECEBIMENTO', titulo: 'Recebimento', documentos: 'Recebimentos confirmados', icon: PackageCheck },
  { id: 'EXPEDICAO', titulo: 'Expedição', documentos: 'Cargas expedidas', icon: Truck },
] as const

function formatarTempo(segundos: number | null) {
  if (segundos === null) return '—'
  if (segundos < 60) return Math.round(segundos) + ' s'
  const minutos = Math.floor(segundos / 60)
  const horas = Math.floor(minutos / 60)
  return horas ? `${horas} h ${minutos % 60} min` : `${minutos} min`
}

export function DashboardOperacionalPage() {
  const [etapa, setEtapa] = useState<EtapaOperacional>('SEPARACAO')
  return (
    <section className="page">
      <PageHeader title="Acompanhamento operacional" icon={Activity}
        description="Acompanhe o volume e o tempo das operações concluídas por usuário." highlight />
      <PeriodoDashboard>{(periodo) => <Desempenho periodo={periodo} etapa={etapa} selecionar={setEtapa} />}</PeriodoDashboard>
    </section>
  )
}

function Desempenho({ periodo, etapa, selecionar }: {
  periodo: PeriodoSelecionado
  etapa: EtapaOperacional
  selecionar: (etapa: EtapaOperacional) => void
}) {
  const consulta = useDesempenhoOperacional(periodo)
  const atual = etapas.find((opcao) => opcao.id === etapa) ?? etapas[0]
  const linhas = consulta.data?.filter((linha) => linha.etapa === etapa) ?? []
  const classificados = linhas.filter((linha) => linha.noRanking)
  const posicoes = new Map(classificados.map((linha, index) => [linha.usuarioId, index + 1]))
  const ordenadas = [...classificados, ...linhas.filter((linha) => !linha.noRanking)]
  const expede = etapa === 'EXPEDICAO'
  const temRanking = 'ranking' in atual
  const totais = linhas.reduce((total, linha) => ({
    documentos: total.documentos + linha.documentos,
    unidades: total.unidades + linha.unidades,
    volumes: total.volumes + linha.volumes,
    segundos: total.segundos + (linha.tempoTotalSegundos ?? 0),
    medidos: total.medidos + linha.temposMedidos,
  }), { documentos: 0, unidades: 0, volumes: 0, segundos: 0, medidos: 0 })

  return (
    <>
      <div className="dashboard-etapas" role="group" aria-label="Etapas da operação">
        {etapas.map(({ id, titulo, icon: Icon }) => (
          <Button key={id} variant={id === etapa ? 'primary' : 'secondary'} aria-pressed={id === etapa}
            onClick={() => selecionar(id)}><Icon size={17} aria-hidden="true" />{titulo}</Button>
        ))}
      </div>
      {consulta.isPending && <Spinner label="Carregando desempenho operacional..." />}
      {consulta.isError && <ErrorState message="Não foi possível carregar o desempenho operacional." onRetry={() => consulta.refetch()} />}
      {consulta.data && <>
        <section className="stat-grid" aria-label={atual.titulo}>
          <CartaoIndicador titulo={atual.documentos} icon={ClipboardList} valor={formatarQuantidade(totais.documentos)} />
          <CartaoIndicador titulo="Unidades processadas" icon={Boxes} valor={formatarQuantidade(totais.unidades)} />
          {expede ? <CartaoIndicador titulo="Volumes expedidos" icon={Truck} valor={formatarQuantidade(totais.volumes)} />
            : <CartaoIndicador titulo="Tempo médio por documento" icon={Clock3}
                valor={formatarTempo(totais.medidos ? totais.segundos / totais.medidos : null)}
                detalhe={`${formatarQuantidade(totais.medidos)} de ${formatarQuantidade(totais.documentos)} com tempo medido`} />}
        </section>

        <section className="panel" aria-label={`Desempenho em ${atual.titulo.toLowerCase()}`}>
          <h2 className="panel__title"><atual.icon size={18} aria-hidden="true" /> {atual.titulo} por usuário</h2>
          <p className="field__hint">
            Cada documento é atribuído a quem concluiu a etapa.
            {temRanking && ` O ranking ordena por quantidade de pedidos concluídos, depois por unidades, e inclui os usuários com a função de ${atual.ranking} no cadastro.`}
            {!expede && ' O tempo mede o intervalo do primeiro registro da etapa até a conclusão.'}
            {etapa === 'CONFERENCIA' && ' A conferência por item é concluída junto com a expedição.'}
          </p>
          {!linhas.length ? <EmptyState title="Nenhuma conclusão no período" message="Altere as datas para consultar outro período." />
            : <div className="dashboard-tabela">
              <table className="table">
                <thead><tr>
                  {temRanking && <th>Posição</th>}<th>Usuário</th><th>{atual.documentos}</th><th>Unidades</th>
                  {expede ? <th>Volumes</th> : <><th>Tempo médio</th><th>Tempo total</th></>}
                </tr></thead>
                <tbody>{ordenadas.map((linha) => {
                  const posicao = posicoes.get(linha.usuarioId)
                  return <tr key={linha.usuarioId ?? 'nao-identificado'}>
                    {temRanking && <td>{posicao ? <span className="badge badge--info">{posicao}º</span> : '—'}</td>}
                    <td><strong>{linha.usuario ?? 'Usuário não identificado'}</strong></td>
                    <td>{formatarQuantidade(linha.documentos)}</td>
                    <td>{formatarQuantidade(linha.unidades)}</td>
                    {expede ? <td>{formatarQuantidade(linha.volumes)}</td> : <>
                      <td>{formatarTempo(linha.tempoMedioSegundos)}
                        <span className="cell-sub">{linha.temposMedidos} de {linha.documentos} medidos</span></td>
                      <td>{formatarTempo(linha.tempoTotalSegundos)}</td>
                    </>}
                  </tr>
                })}</tbody>
              </table>
            </div>}
        </section>
      </>}
    </>
  )
}