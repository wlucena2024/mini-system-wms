import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ClipboardCheck, Plus } from 'lucide-react'
import { get } from '../api/client'
import { criarCiclo, listarCiclos, ciclosKey, listarResponsaveis, acuracidadeCiclos, atribuirCiclo,
  cancelarCiclo, podeContarCiclo } from '../api/ciclosInventario'
import type { TarefaCiclo } from '../api/ciclosInventario'
import { useAuth } from '../auth/AuthContext'
import { ROTA_COLETOR_INVENTARIO } from '../auth/permissoesTelas'
import { Button } from '../components/Button'
import { Modal } from '../components/Modal'
import { ErrorState } from '../components/ErrorState'
import { PageHeader } from '../components/PageHeader'
import { SelecionarSaldoLote } from '../components/SelecionarSaldoLote'
import { TablePanel } from '../components/TablePanel'
import { useSaldosEstoque } from '../hooks/useConsultasOperacionais'

const SITUACOES = { PENDENTE: 'Pendente', RECONTAGEM: 'Aguardando recontagem', EM_APROVACAO: 'Em aprovação', CONCLUIDA: 'Concluída', CANCELADA: 'Cancelada' }
const data = (iso: string) => iso.split('-').reverse().join('/')

export function CiclosInventarioPage() {
  const cache = useQueryClient()
  const { usuario } = useAuth()
  const supervisor = usuario?.perfil === 'SUPERVISOR'
  const [pagina, setPagina] = useState(0)
  const [nova, setNova] = useState(false)
  const [edicao, setEdicao] = useState<TarefaCiclo | null>(null)
  const [responsavel, setResponsavel] = useState('')
  const lista = useQuery({ queryKey: [...ciclosKey, pagina], queryFn: () => listarCiclos(pagina) })
  const historico = useQuery({ queryKey: [...ciclosKey, 'acuracidade'], queryFn: acuracidadeCiclos })
  const equipe = useQuery({ queryKey: [...ciclosKey, 'equipe'], enabled: supervisor, queryFn: listarResponsaveis })
  const atualizar = useMutation({
    mutationFn: (acao: 'atribuir' | 'cancelar') => acao === 'cancelar'
      ? cancelarCiclo(edicao!.id) : atribuirCiclo(edicao!.id, responsavel ? Number(responsavel) : null),
    onSuccess: () => { setEdicao(null); void cache.invalidateQueries({ queryKey: ciclosKey }) },
  })

  return <section className="page">
    <PageHeader title="Inventário cíclico" icon={ClipboardCheck}>
      {supervisor && <Button iconLeft={<Plus size={16} />} onClick={() => setNova(true)}>Programar contagem</Button>}
    </PageHeader>
    <TablePanel title="Agenda de contagens" count={lista.data?.length ?? 0}>
      {lista.isLoading && <p role="status">Carregando tarefas…</p>}
      {lista.error && <ErrorState message={lista.error.message} onRetry={() => lista.refetch()} />}
      {lista.data?.length === 0 && <p>Nenhuma tarefa nesta página.</p>}
      {Boolean(lista.data?.length) && <table className="table">
        <thead><tr><th>Produto</th><th>Posição / lote</th><th>Prazo</th><th>Responsável</th><th>Situação</th><th>Ações</th></tr></thead>
        <tbody>{lista.data?.map((t) => <tr key={t.id}>
          <td>{t.sku}<span className="cell-sub">{t.produto}</span></td>
          <td>{t.endereco ?? (t.lote ? 'Sem endereço' : 'Produto inteiro')}{t.lote && <span className="cell-sub">Lote {t.lote}</span>}</td>
          <td>{data(t.prazo)}{t.intervaloDias && <span className="cell-sub">A cada {t.intervaloDias} dias</span>}</td>
          <td>{t.responsavel ?? 'Sem atribuição'}</td>
          <td>{SITUACOES[t.situacao]}{t.atrasada && <span className="cell-sub field-error">Atrasada</span>}</td>
          <td><div className="filters__actions">
            {(podeContarCiclo(t, usuario) || t.situacao === 'RECONTAGEM') &&
              <Link className="btn btn--secondary btn--sm" to={ROTA_COLETOR_INVENTARIO}>Abrir coletor</Link>}
            {t.contagemId && <Link className="btn btn--secondary btn--sm" to={'/estoque/inventario?contagem=' + t.contagemId}>Abrir contagem</Link>}
            {supervisor && t.situacao === 'PENDENTE' && <Button size="sm" variant="secondary"
              onClick={() => { atualizar.reset(); setEdicao(t); setResponsavel(t.responsavelId?.toString() ?? '') }}>Gerenciar</Button>}
          </div></td>
        </tr>)}</tbody>
      </table>}
      {(pagina > 0 || lista.data?.length === 50) && <div className="filters__actions">
        <Button variant="secondary" disabled={!pagina || lista.isFetching} onClick={() => setPagina(pagina - 1)}>Anterior</Button>
        <Button variant="secondary" disabled={lista.data?.length !== 50 || lista.isFetching} onClick={() => setPagina(pagina + 1)}>Próxima</Button>
      </div>}
    </TablePanel>
    <TablePanel title="Acuracidade das últimas oito semanas" count={historico.data?.length ?? 0}>
      {historico.error && <ErrorState message={historico.error.message} onRetry={() => historico.refetch()} />}
      <table className="table">
        <thead><tr><th>Semana de</th><th>Contagens aprovadas</th><th>Contagens sem diferença</th><th>Acuracidade</th></tr></thead>
        <tbody>{historico.data?.map((s) => {
          const percentual = s.contagens ? s.exatas / s.contagens * 100 : null
          return <tr key={s.inicio}><td>{data(s.inicio)}</td><td>{s.contagens}</td><td>{s.exatas}</td>
            <td>{percentual === null ? '—' : <><progress max={100} value={percentual} aria-label={'Acuracidade na semana de ' + data(s.inicio)} />
              {' '}{percentual.toLocaleString('pt-BR', { maximumFractionDigits: 1 })}%</>}</td></tr>
        })}</tbody>
      </table>
    </TablePanel>
    {nova && <NovaTarefa equipe={equipe.data ?? []} erroEquipe={equipe.error?.message}
      onClose={() => setNova(false)} onSuccess={() => { setNova(false); setPagina(0); void cache.invalidateQueries({ queryKey: ciclosKey }) }} />}
    {edicao && <Modal open title={'Gerenciar tarefa #' + edicao.id} onClose={() => { if (!atualizar.isPending) setEdicao(null) }}>
      <div className="form">
        <label className="field"><span className="field__label">Responsável</span>
          <select className="field__input" value={responsavel} onChange={(e) => setResponsavel(e.target.value)}>
            <option value="">Sem atribuição</option>
            {equipe.data?.map((u) => <option value={u.id} key={u.id}>{u.nome}</option>)}
          </select>
        </label>
        {(atualizar.error || equipe.error) && <p className="field-error" role="alert">{(atualizar.error ?? equipe.error)?.message}</p>}
        <div className="filters__actions">
          <Button loading={atualizar.isPending} onClick={() => atualizar.mutate('atribuir')}>Salvar responsável</Button>
          <Button variant="danger" disabled={atualizar.isPending} onClick={() => atualizar.mutate('cancelar')}>Cancelar tarefa</Button>
        </div>
      </div>
    </Modal>}
  </section>
}

function NovaTarefa({ equipe, erroEquipe, onClose, onSuccess }: {
  equipe: { id: number; nome: string }[]; erroEquipe?: string; onClose: () => void; onSuccess: () => void
}) {
  const [produto, setProduto] = useState('')
  const [posicao, setPosicao] = useState('')
  const [lote, setLote] = useState('')
  const [responsavel, setResponsavel] = useState('')
  const [prazo, setPrazo] = useState('')
  const [intervalo, setIntervalo] = useState('')
  const produtos = useSaldosEstoque()
  const enderecos = useQuery({ queryKey: ['enderecos', 'cadastro'], queryFn: () => get<{ id: number; codigo: string }[]>('/enderecos') })
  const controla = produtos.data?.find((p) => String(p.id) === produto)?.controlaLote
  const salvar = useMutation({
    mutationFn: () => criarCiclo({ produtoId: Number(produto), enderecoId: posicao ? Number(posicao) : undefined,
      saldoLoteId: lote ? Number(lote) : undefined, responsavelId: responsavel ? Number(responsavel) : undefined,
      prazo, intervaloDias: intervalo ? Number(intervalo) : undefined }),
    onSuccess,
  })

  return <Modal open title="Programar contagem" onClose={() => { if (!salvar.isPending) onClose() }}>
    <form className="form" onSubmit={(e) => { e.preventDefault(); salvar.mutate() }}>
      <label className="field"><span className="field__label">Produto</span>
        <select className="field__input" required value={produto} onChange={(e) => {
          setProduto(e.target.value); setPosicao(''); setLote('')
        }}>
          <option value="">Selecione</option>
          {produtos.data?.map((p) => <option key={p.id} value={p.id}>{p.codigo} · {p.nome}</option>)}
        </select>
      </label>
      {controla ? <SelecionarSaldoLote key={produto} produtoId={Number(produto)} value={lote} onChange={setLote} modo="contagem" />
        : <label className="field"><span className="field__label">Posição</span>
          <select className="field__input" value={posicao} onChange={(e) => setPosicao(e.target.value)}>
            <option value="">Produto inteiro</option>
            {enderecos.data?.map((p) => <option key={p.id} value={p.id}>{p.codigo}</option>)}
          </select>
        </label>}
      <label className="field"><span className="field__label">Responsável</span>
        <select className="field__input" value={responsavel} onChange={(e) => setResponsavel(e.target.value)}>
          <option value="">Sem atribuição</option>
          {equipe.map((u) => <option key={u.id} value={u.id}>{u.nome}</option>)}
        </select>
      </label>
      <label className="field"><span className="field__label">Prazo</span>
        <input className="field__input" type="date" required value={prazo} onChange={(e) => setPrazo(e.target.value)} />
      </label>
      <label className="field"><span className="field__label">Repetir a cada quantos dias</span>
        <input className="field__input" type="number" min={1} max={365} value={intervalo} placeholder="Sem repetição"
          onChange={(e) => setIntervalo(e.target.value)} />
      </label>
      {(salvar.error || produtos.error || enderecos.error || erroEquipe) && <p className="field-error" role="alert">
        {(salvar.error ?? produtos.error ?? enderecos.error)?.message ?? erroEquipe}</p>}
      <Button type="submit" loading={salvar.isPending} disabled={Boolean(controla && !lote)}>Programar</Button>
    </form>
  </Modal>
}
