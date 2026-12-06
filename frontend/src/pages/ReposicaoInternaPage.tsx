import { useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { PackagePlus } from 'lucide-react'
import { confirmarReposicao, enderecosKey, excluirRegraReposicao, listarEnderecos, listarReposicao,
  reposicaoInternaKey, salvarRegraReposicao, type RegraReposicao } from '../api/logisticaInterna'
import { useAuth } from '../auth/AuthContext'
import { ROTA_COLETOR_REPOSICAO } from '../auth/permissoesTelas'
import { Button } from '../components/Button'
import { ConfirmDialog } from '../components/ConfirmDialog'
import { ErrorState } from '../components/ErrorState'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { PaginacaoLista } from '../components/PaginacaoLista'
import { TablePanel } from '../components/TablePanel'
import { useSaldosEstoque } from '../hooks/useConsultasOperacionais'
import { useToast } from '../hooks/useToast'
import { normalizarEtiqueta } from '../utils/etiqueta'

export function ReposicaoInternaPage({ coletor = false }: { coletor?: boolean }) {
  const { usuario } = useAuth()
  const supervisor = !coletor && usuario?.perfil === 'SUPERVISOR'
  const cache = useQueryClient()
  const { showToast } = useToast()
  const [pagina, setPagina] = useState(0)
  const [produto, setProduto] = useState('')
  const [destino, setDestino] = useState('')
  const [minimo, setMinimo] = useState('')
  const [tarefa, setTarefa] = useState<RegraReposicao>()
  const [remover, setRemover] = useState<RegraReposicao>()
  const [quantidade, setQuantidade] = useState('')
  const [etiquetaOrigem, setEtiquetaOrigem] = useState('')
  const [etiquetaDestino, setEtiquetaDestino] = useState('')
  const [etiquetaLote, setEtiquetaLote] = useState('')
  const produtos = useSaldosEstoque(supervisor)
  const enderecos = useQuery({ queryKey: enderecosKey, queryFn: listarEnderecos, enabled: supervisor })
  const lista = useQuery({ queryKey: [...reposicaoInternaKey, pagina], queryFn: () => listarReposicao(pagina) })
  const atualizar = () => void cache.invalidateQueries({ queryKey: reposicaoInternaKey })
  const salvar = useMutation({
    mutationFn: () => salvarRegraReposicao(Number(produto), Number(destino), Number(minimo)),
    onSuccess: () => { setMinimo(''); atualizar(); showToast('Regra salva.', 'success') },
  })
  const excluir = useMutation({
    mutationFn: excluirRegraReposicao,
    onSuccess: () => { setRemover(undefined); atualizar(); showToast('Regra removida.', 'success') },
  })
  const repor = useMutation({
    networkMode: 'always',
    mutationFn: (regra: RegraReposicao) => confirmarReposicao(regra.id, {
      origemId: regra.sugestao!.origemId, saldoLoteId: regra.sugestao!.saldoLoteId, quantidade: Number(quantidade),
      etiquetaOrigem: normalizarEtiqueta(etiquetaOrigem), etiquetaDestino: normalizarEtiqueta(etiquetaDestino),
      etiquetaLote: etiquetaLote ? normalizarEtiqueta(etiquetaLote) : undefined,
    }),
    onSuccess: () => {
      setTarefa(undefined)
      atualizar()
      void cache.invalidateQueries({ queryKey: ['enderecos'] })
      void cache.invalidateQueries({ queryKey: ['lotes'] })
      showToast('Reposição concluída.', 'success')
    },
  })

  function abrir(regra: RegraReposicao) {
    repor.reset()
    setQuantidade(String(regra.sugestao?.quantidade ?? ''))
    setEtiquetaOrigem('')
    setEtiquetaDestino('')
    setEtiquetaLote('')
    setTarefa(regra)
  }

  function executar(evento: FormEvent) {
    evento.preventDefault()
    if (tarefa?.sugestao) repor.mutate(tarefa)
  }

  return <section className="page">
    <PageHeader title="Reposição interna" icon={PackagePlus}>
      {!coletor && <Link className="btn btn--secondary" to={ROTA_COLETOR_REPOSICAO}>Abrir coletor</Link>}
    </PageHeader>
    {supervisor && <form className="panel filters" onSubmit={(evento) => { evento.preventDefault(); salvar.mutate() }}>
      <label className="field"><span className="field__label">Produto</span>
        <select required className="field__input" value={produto} onChange={(e) => setProduto(e.target.value)}>
          <option value="">Selecione o produto</option>
          {produtos.data?.map((p) => <option key={p.id} value={p.id}>{p.codigo} · {p.nome}</option>)}
        </select>
      </label>
      <label className="field"><span className="field__label">Posição de separação</span>
        <select required className="field__input" value={destino} onChange={(e) => setDestino(e.target.value)}>
          <option value="">Selecione a posição</option>
          {enderecos.data?.map((e) => <option key={e.id} value={e.id}>{e.codigo}</option>)}
        </select>
      </label>
      <label className="field"><span className="field__label">Mínimo disponível</span>
        <input required type="number" min={1} max={2147483647} className="field__input" value={minimo} onChange={(e) => setMinimo(e.target.value)} />
      </label>
      <Button type="submit" loading={salvar.isPending}>Salvar regra</Button>
      {(salvar.error ?? produtos.error ?? enderecos.error) && <p role="alert" className="field-error">
        {(salvar.error ?? produtos.error ?? enderecos.error)?.message}</p>}
    </form>}
    <TablePanel title="Posições de separação" count={lista.data?.length ?? 0}>
      {lista.isLoading && <p role="status">Carregando regras…</p>}
      {lista.error && <ErrorState message={lista.error.message} onRetry={() => lista.refetch()} />}
      {lista.data?.length === 0 && <p>Nenhuma regra nesta página.</p>}
      {Boolean(lista.data?.length) && <table className="table">
        <thead><tr><th>Produto</th><th>Posição</th><th>Mínimo</th><th>Disponível</th><th>Sugestão</th><th>Ações</th></tr></thead>
        <tbody>{lista.data?.map((regra) => <tr key={regra.id}>
          <td>{regra.sku}<span className="cell-sub">{regra.produto}</span></td>
          <td>{regra.destino}</td><td>{regra.minimo}</td><td>{regra.disponivel}</td>
          <td>{regra.sugestao ? <>
            {regra.sugestao.quantidade} de {regra.sugestao.origem}
            {regra.sugestao.lote && <span className="cell-sub">Lote {regra.sugestao.lote}</span>}
          </> : regra.disponivel >= regra.minimo ? 'Mínimo atendido' : 'Sem origem livre'}</td>
          <td><div className="filters__actions">
            {coletor && regra.sugestao && <Button size="sm" onClick={() => abrir(regra)}>Repor</Button>}
            {supervisor && <>
              <Button variant="secondary" size="sm" onClick={() => {
                setProduto(String(regra.produtoId)); setDestino(String(regra.destinoId)); setMinimo(String(regra.minimo))
              }}>Editar mínimo</Button>
              <Button variant="secondary" size="sm" onClick={() => { excluir.reset(); setRemover(regra) }}>Remover</Button>
            </>}
          </div></td>
        </tr>)}</tbody>
      </table>}
    </TablePanel>
    <PaginacaoLista pagina={pagina} temMais={lista.data?.length === 50} carregando={lista.isFetching} mudar={setPagina} />
    {remover && <ConfirmDialog open title="Remover regra de reposição"
      message={excluir.error?.message ?? `Remover o mínimo de ${remover.sku} na posição ${remover.destino}?`}
      confirmLabel="Remover" onConfirm={() => { if (!excluir.isPending) excluir.mutate(remover.id) }}
      onCancel={() => { if (!excluir.isPending) setRemover(undefined) }} />}
    {tarefa?.sugestao && <Modal open title="Confirmar reposição" onClose={() => { if (!repor.isPending) setTarefa(undefined) }}
      footer={<Button type="submit" form="reposicao-interna-form" loading={repor.isPending}>Confirmar movimentação</Button>}>
      <form id="reposicao-interna-form" onSubmit={executar}>
        <p>{tarefa.sku} · {tarefa.sugestao.origem} → {tarefa.destino}</p>
        <label className="field"><span className="field__label">Etiqueta de origem</span>
          <input required autoFocus className="field__input" value={etiquetaOrigem} onChange={(e) => setEtiquetaOrigem(e.target.value)} />
        </label>
        {tarefa.sugestao.lote && <label className="field"><span className="field__label">Etiqueta do lote {tarefa.sugestao.lote}</span>
          <input required className="field__input" value={etiquetaLote} onChange={(e) => setEtiquetaLote(e.target.value)} />
        </label>}
        <label className="field"><span className="field__label">Etiqueta de destino</span>
          <input required className="field__input" value={etiquetaDestino} onChange={(e) => setEtiquetaDestino(e.target.value)} />
        </label>
        <label className="field"><span className="field__label">Quantidade</span>
          <input required type="number" min={1} max={tarefa.sugestao.quantidade} className="field__input"
            value={quantidade} onChange={(e) => setQuantidade(e.target.value)} />
        </label>
        {repor.error && <p className="field-error" role="alert">{repor.error.message}</p>}
      </form>
    </Modal>}
  </section>
}
