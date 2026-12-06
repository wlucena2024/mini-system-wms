import { useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { MapPin } from 'lucide-react'
import { armazenagemKey, atribuirArmazenagem, cancelarArmazenagem, concluirArmazenagem,
  enderecosKey, listarArmazenagem, listarEnderecos, type TarefaArmazenagem } from '../api/logisticaInterna'
import { useAuth } from '../auth/AuthContext'
import { ROTA_COLETOR_ARMAZENAGEM } from '../auth/permissoesTelas'
import { Button } from '../components/Button'
import { ErrorState } from '../components/ErrorState'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { PaginacaoLista } from '../components/PaginacaoLista'
import { TablePanel } from '../components/TablePanel'
import { useToast } from '../hooks/useToast'
import { normalizarEtiqueta } from '../utils/etiqueta'

type Acao = 'atribuir' | 'concluir' | 'cancelar'
const status = { PENDENTE: 'Pendente', CONCLUIDA: 'Concluída', CANCELADA: 'Cancelada' }

export function ArmazenagemPage({ coletor = false }: { coletor?: boolean }) {
  const { usuario } = useAuth()
  const supervisor = !coletor && usuario?.perfil === 'SUPERVISOR'
  const cache = useQueryClient()
  const { showToast } = useToast()
  const [pagina, setPagina] = useState(0)
  const [pendentes, setPendentes] = useState(true)
  const [edicao, setEdicao] = useState<{ tarefa: TarefaArmazenagem; acao: Acao }>()
  const [valor, setValor] = useState('')
  const lista = useQuery({ queryKey: [...armazenagemKey, pendentes, pagina], queryFn: () => listarArmazenagem(pendentes, pagina) })
  const enderecos = useQuery({ queryKey: enderecosKey, queryFn: listarEnderecos, enabled: edicao?.acao === 'atribuir' })
  const gravar = useMutation({
    networkMode: 'always',
    mutationFn: ({ tarefa, acao }: NonNullable<typeof edicao>) => {
      if (acao === 'atribuir') return atribuirArmazenagem(tarefa.id, Number(valor))
      if (acao === 'cancelar') return cancelarArmazenagem(tarefa.id, valor.trim())
      return concluirArmazenagem(tarefa.id, normalizarEtiqueta(valor))
    },
    onSuccess: () => {
      setEdicao(undefined)
      showToast('Armazenagem atualizada.', 'success')
      for (const chave of [armazenagemKey, ['enderecos'], ['lotes'], ['reposicao-interna']]) {
        void cache.invalidateQueries({ queryKey: chave })
      }
    },
  })

  function abrir(tarefa: TarefaArmazenagem, acao: Acao) {
    gravar.reset()
    setValor(acao === 'atribuir' ? tarefa.destinoId?.toString() ?? '' : '')
    setEdicao({ tarefa, acao })
  }

  function confirmar(evento: FormEvent) {
    evento.preventDefault()
    if (edicao) gravar.mutate(edicao)
  }

  return <section className="page">
    <PageHeader title="Armazenagem" icon={MapPin}>
      {!coletor && <Link className="btn btn--secondary" to={ROTA_COLETOR_ARMAZENAGEM}>Abrir coletor</Link>}
      {!coletor && <Button variant="secondary" onClick={() => { setPendentes(!pendentes); setPagina(0) }}>
        {pendentes ? 'Ver histórico' : 'Ver pendências'}
      </Button>}
    </PageHeader>
    <TablePanel title={pendentes ? 'Mercadorias aguardando armazenagem' : 'Histórico de armazenagem'} count={lista.data?.length ?? 0}>
      {lista.isLoading && <p role="status">Carregando tarefas…</p>}
      {lista.error && <ErrorState message={lista.error.message} onRetry={() => lista.refetch()} />}
      {lista.data?.length === 0 && <p>Nenhuma tarefa nesta página.</p>}
      {Boolean(lista.data?.length) && <table className="table">
        <thead><tr><th>Produto</th><th>Recebimento</th><th>Quantidade</th><th>Destino</th><th>Situação</th><th>Ações</th></tr></thead>
        <tbody>{lista.data?.map((tarefa) => <tr key={tarefa.id}>
          <td>{tarefa.sku}<span className="cell-sub">{tarefa.produto}{tarefa.lote && ' · Lote ' + tarefa.lote}</span></td>
          <td>{tarefa.nota ?? '#' + tarefa.recebimentoId}</td><td>{tarefa.quantidade}</td>
          <td>{tarefa.destino ?? 'Aguardando destino'}</td>
          <td>{status[tarefa.situacao]}{tarefa.concluidoPor && <span className="cell-sub">{tarefa.concluidoPor}</span>}
            {tarefa.motivoCancelamento && <span className="cell-sub">{tarefa.motivoCancelamento}</span>}</td>
          <td>{tarefa.situacao === 'PENDENTE' && <div className="filters__actions">
            {supervisor && <>
              <Button variant="secondary" size="sm" onClick={() => abrir(tarefa, 'atribuir')}>Definir destino</Button>
              <Button variant="secondary" size="sm" onClick={() => abrir(tarefa, 'cancelar')}>Cancelar</Button>
            </>}
            {coletor && <Button size="sm" disabled={!tarefa.destinoId} onClick={() => abrir(tarefa, 'concluir')}>Ler destino</Button>}
          </div>}</td>
        </tr>)}</tbody>
      </table>}
    </TablePanel>
    <PaginacaoLista pagina={pagina} temMais={lista.data?.length === 50} carregando={lista.isFetching} mudar={setPagina} />
    {edicao && <Modal open title={edicao.acao === 'atribuir' ? 'Definir destino' : edicao.acao === 'cancelar'
      ? 'Cancelar tarefa' : 'Confirmar armazenagem'} onClose={() => { if (!gravar.isPending) setEdicao(undefined) }}
      footer={<Button type="submit" form="armazenagem-form" loading={gravar.isPending} disabled={!valor.trim()}>Confirmar</Button>}>
      <form id="armazenagem-form" onSubmit={confirmar}>
        <p>{edicao.tarefa.sku} · {edicao.tarefa.quantidade} unidades{edicao.tarefa.lote && ' · Lote ' + edicao.tarefa.lote}</p>
        {edicao.acao === 'atribuir' ? <label className="field">
          <span className="field__label">Posição de destino</span>
          <select required className="field__input" value={valor} onChange={(evento) => setValor(evento.target.value)}>
            <option value="">Selecione a posição</option>
            {enderecos.data?.map((endereco) => <option key={endereco.id} value={endereco.id}>{endereco.codigo}</option>)}
          </select>
          {enderecos.error && <span className="field-error">{enderecos.error.message}</span>}
        </label> : <label className="field">
          <span className="field__label">{edicao.acao === 'cancelar' ? 'Motivo' : 'Etiqueta de ' + edicao.tarefa.destino}</span>
          <input className="field__input" autoFocus value={valor} maxLength={160} required
            onChange={(evento) => setValor(evento.target.value)} />
        </label>}
        {gravar.error && <p className="field-error" role="alert">{gravar.error.message}</p>}
      </form>
    </Modal>}
  </section>
}
