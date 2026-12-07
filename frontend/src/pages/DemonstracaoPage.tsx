import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { FlaskConical } from 'lucide-react'
import { Link } from 'react-router-dom'
import { get, post } from '../api/client'
import { useAuth } from '../auth/AuthContext'
import { podeAcessarRota, ROTA_COLETOR_RECEBIMENTO, ROTAS_COLETORES_SAIDA } from '../auth/permissoesTelas'
import { Button } from '../components/Button'
import { ErrorState } from '../components/ErrorState'
import { PageHeader } from '../components/PageHeader'
import { Spinner } from '../components/Spinner'
import { StatusBadge } from '../components/StatusBadge'

interface Cenario {
  recebimentoId: number
  nota: string
  recebimentoStatus: string
  pedidoId: number
  pedido: string
  pedidoStatus: string
  expedicaoId: number | null
  cargaId: number | null
  cargaEstado: string | null
  ean: string
  etiquetaEndereco: string
  endereco: string
}
interface Painel { cenario: Cenario | null; podePreparar: boolean }

export function DemonstracaoPage() {
  const { usuario } = useAuth()
  const cache = useQueryClient()
  const chave = ['demonstracao', usuario?.armazemId]
  const consulta = useQuery({ queryKey: chave, queryFn: () => get<Painel>('/demonstracao'), refetchInterval: 15_000 })
  const preparar = useMutation({
    mutationFn: () => post<Painel>('/demonstracao/cenario'),
    onSuccess: (resultado) => { cache.setQueryData(chave, resultado) },
  })
  const cenario = consulta.data?.cenario
  const etapas = cenario ? [
    { titulo: 'Receber mercadoria', link: `${ROTA_COLETOR_RECEBIMENTO}?nota=${cenario.recebimentoId}`,
      detalhe: `Confira 6 unidades da nota ${cenario.nota} e conclua o recebimento.` },
    { titulo: 'Armazenar a entrada', link: '/estoque/armazenagem',
      detalhe: `Atribua a posição ${cenario.endereco} à tarefa. No coletor, confira a etiqueta ${cenario.etiquetaEndereco}.` },
    { titulo: 'Separar o pedido', link: `${ROTAS_COLETORES_SAIDA.separacao}?documento=${cenario.pedidoId}`,
      detalhe: `Separe 3 unidades do pedido ${cenario.pedido} na posição ${cenario.endereco}.` },
    { titulo: 'Conferir e etiquetar o volume', link: `/coletor/checkout?documento=${cenario.pedidoId}`,
      detalhe: 'Abra um volume, confira as três unidades e conclua o checkout.' },
    { titulo: 'Confirmar a expedição',
      link: cenario.expedicaoId ? `${ROTAS_COLETORES_SAIDA.expedicao}?documento=${cenario.expedicaoId}` : '/expedicoes',
      detalhe: 'Localize o pedido e confirme a expedição após o checkout.' },
    { titulo: 'Carregar, coletar e entregar', link: cenario.cargaId ? `/cargas?carga=${cenario.cargaId}` : '/cargas',
      detalhe: 'Crie a carga para uma transportadora fictícia, confira a etiqueta do volume no carregamento e registre a coleta e a entrega.' },
  ] : []

  return <section className="page">
    <PageHeader title="Roteiro de demonstração" icon={FlaskConical}
      description="Simule uma operação completa com mercadorias, documentos e estoque fictícios." highlight />
    {consulta.isPending && <Spinner label="Carregando demonstração…" />}
    {consulta.error && <ErrorState message={consulta.error.message} onRetry={() => void consulta.refetch()} />}
    {preparar.error && <p role="alert" className="field-error">{preparar.error.message}</p>}
    {consulta.data && !cenario && <section className="panel form">
      <h2 className="panel__title">Preparar dados fictícios</h2>
      <p>O roteiro cria um produto, uma posição com estoque, uma nota a receber e um pedido para separar.</p>
      {consulta.data.podePreparar
        ? <Button loading={preparar.isPending} onClick={() => preparar.mutate()}>Preparar cenário</Button>
        : <p>O Supervisor titular prepara o cenário da unidade.</p>}
    </section>}
    {cenario && <>
      <section className="panel form">
        <h2 className="panel__title">Dados do cenário</h2>
        <p>Código de barras <code>{cenario.ean}</code> · Etiqueta da posição <code>{cenario.etiquetaEndereco}</code></p>
        <div className="filters">
          <span>Recebimento <StatusBadge status={cenario.recebimentoStatus} /></span>
          <span>Pedido {cenario.pedido} <StatusBadge status={cenario.pedidoStatus} /></span>
          {cenario.cargaEstado && <span>Carga #{cenario.cargaId} <StatusBadge status={cenario.cargaEstado} /></span>}
        </div>
      </section>
      <ol className="form">
        {etapas.map(({ titulo, detalhe, link }) => <li className="panel" key={titulo}>
          <h2 className="panel__title">{titulo}</h2>
          <p>{detalhe}</p>
          {podeAcessarRota(usuario, link.split('?')[0]) && (
            <Link className="btn btn--secondary" to={link}>Abrir etapa</Link>
          )}
        </li>)}
      </ol>
    </>}
  </section>
}
