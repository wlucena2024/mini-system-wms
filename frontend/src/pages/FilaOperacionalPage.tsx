import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ClipboardList } from 'lucide-react'
import { Link } from 'react-router-dom'
import { get, put } from '../api/client'
import { useAuth } from '../auth/AuthContext'
import { ROTAS_COLETORES_SAIDA } from '../auth/permissoesTelas'
import { Button } from '../components/Button'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { PageHeader } from '../components/PageHeader'
import { Spinner } from '../components/Spinner'
import { TablePanel } from '../components/TablePanel'
import { formatarDataIso } from '../utils/semana'

const rotas = {
  SEPARACAO: { titulo: 'Separação', url: ROTAS_COLETORES_SAIDA.separacao },
  CONFERENCIA: { titulo: 'Conferência', url: ROTAS_COLETORES_SAIDA.checkout },
  EXPEDICAO: { titulo: 'Expedição', url: ROTAS_COLETORES_SAIDA.expedicao },
} as const

interface Tarefa {
  pedidoId: number
  documentoId: number
  numero: string
  etapa: keyof typeof rotas
  prazo: string
  usuarioId: number | null
  responsavel: string | null
  prioridade: number
  coletor: boolean
}

interface Responsavel { id: number; nome: string; separador: boolean; conferente: boolean }

const BASE = '/fila-operacional'
const prioridades = ['Normal', 'Alta', 'Urgente']

export function FilaOperacionalPage() {
  const { usuario } = useAuth()
  const supervisor = usuario?.perfil === 'SUPERVISOR'
  const cache = useQueryClient()
  const [minhas, setMinhas] = useState(false)
  const fila = useQuery({
    queryKey: ['fila-operacional', minhas], queryFn: () => get<Tarefa[]>(BASE, { minhas }),
    refetchInterval: 30_000,
  })
  const responsaveis = useQuery({
    queryKey: ['fila-operacional', 'responsaveis'], enabled: supervisor,
    queryFn: () => get<Responsavel[]>(BASE + '/responsaveis'),
  })
  const atribuir = useMutation({
    mutationFn: ({ tarefa, usuarioId, prioridade }: { tarefa: Tarefa; usuarioId: number | null; prioridade: number }) =>
      put<void>(BASE + '/' + tarefa.pedidoId + '/' + tarefa.etapa, { usuarioId, prioridade }),
    onSuccess: () => cache.invalidateQueries({ queryKey: ['fila-operacional'] }),
  })

  return (
    <section className="page">
      <PageHeader title="Fila operacional" icon={ClipboardList}
        description="Pedidos por etapa, prioridade, prazo e responsável." highlight />
      <div className="filters">
        <label><input type="checkbox" checked={minhas} onChange={(e) => setMinhas(e.target.checked)} /> Minhas tarefas</label>
      </div>
      {fila.isPending && <Spinner label="Carregando fila..." />}
      {fila.isError && <ErrorState message="Não foi possível carregar a fila." onRetry={() => fila.refetch()} />}
      {responsaveis.isError && <ErrorState message="Não foi possível carregar os operadores." onRetry={() => responsaveis.refetch()} />}
      {atribuir.isError && <p role="alert" className="field-error">{atribuir.error.message}</p>}
      {fila.data?.length === 0 && <EmptyState title="Nenhuma tarefa" message="Nenhum pedido nesta seleção." />}
      {fila.data && fila.data.length > 0 && <TablePanel title="Tarefas em aberto" count={fila.data.length}>
        <table className="table"><thead><tr><th>Pedido</th><th>Etapa</th><th>Prazo</th>
          <th>Prioridade</th><th>Responsável</th><th>Ações</th></tr></thead>
          <tbody>{fila.data.map((tarefa) => {
            const etapa = rotas[tarefa.etapa]
            const elegiveis = responsaveis.data?.filter((r) => tarefa.etapa === 'SEPARACAO' ? r.separador
              : tarefa.etapa === 'CONFERENCIA' ? r.conferente : true)
            return <tr key={tarefa.pedidoId + '-' + tarefa.etapa}>
              <td>{tarefa.numero}</td><td>{etapa.titulo}</td><td>{formatarDataIso(tarefa.prazo)}</td>
              <td>{prioridades[tarefa.prioridade]}</td><td>{tarefa.responsavel ?? 'Sem atribuição'}</td>
              <td>
                <Link className="btn btn--secondary btn--sm" to={(tarefa.coletor ? etapa.url : '/expedicoes') + '?documento=' + tarefa.documentoId}>Abrir etapa</Link>
                {supervisor && <form className="filters" key={tarefa.usuarioId + '-' + tarefa.prioridade} onSubmit={(evento) => {
                  evento.preventDefault()
                  const dados = new FormData(evento.currentTarget)
                  atribuir.mutate({ tarefa, usuarioId: dados.get('responsavel') ? Number(dados.get('responsavel')) : null,
                    prioridade: Number(dados.get('prioridade')) })
                }}>
                  <select aria-label={'Responsável de ' + tarefa.numero} className="field__input" name="responsavel"
                    defaultValue={tarefa.usuarioId ?? ''} disabled={!elegiveis}>
                    <option value="">Sem atribuição</option>
                    {elegiveis?.map((r) => <option key={r.id} value={r.id}>{r.nome}</option>)}
                  </select>
                  <select aria-label={'Prioridade de ' + tarefa.numero} className="field__input" name="prioridade" defaultValue={tarefa.prioridade}>
                    {prioridades.map((prioridade, indice) => <option key={prioridade} value={indice}>{prioridade}</option>)}
                  </select>
                  <Button size="sm" type="submit" disabled={atribuir.isPending || !elegiveis}>Salvar atribuição</Button>
                </form>}
              </td>
            </tr>
          })}</tbody>
        </table>
      </TablePanel>}
    </section>
  )
}