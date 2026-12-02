import { useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ClipboardList, Plus, Trash2 } from 'lucide-react'
import { criarPrevisao, decidirPrevisao, formatarDataPrevisao, listarPrevisoes, obterPrevisao,
  previsaoDisponivel, previsoesKey } from '../api/previsoesRecebimento'
import type { DecisaoPrevisao, SituacaoPrevisao } from '../api/previsoesRecebimento'
import type { OpcaoEntidade } from '../api/dadosMestres'
import { useAuth } from '../auth/AuthContext'
import { Button } from '../components/Button'
import { ErrorState } from '../components/ErrorState'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { SelecionarEntidade } from '../components/SelecionarEntidade'
import { TablePanel } from '../components/TablePanel'
import { useProdutosParaRecebimento } from '../hooks/useConsultasOperacionais'

const SITUACOES: Record<SituacaoPrevisao, string> = {
  ABERTA: 'Aberta', PARCIAL: 'Parcial', RECEBIDA: 'Recebida',
  COM_DIVERGENCIA: 'Com divergência', CANCELADA: 'Cancelada', ENCERRADA: 'Encerrada com diferença',
}
const NOTAS = { RASCUNHO: 'Rascunho', CONFIRMADO: 'Confirmada', CANCELADO: 'Cancelada' }
const linhaVazia = { produto: '', quantidade: '' }

export function PrevisoesRecebimentoPage() {
  const cache = useQueryClient()
  const [params, setParams] = useSearchParams()
  const id = Number(params.get('id'))
  const [busca, setBusca] = useState('')
  const [pagina, setPagina] = useState(0)
  const [criando, setCriando] = useState(false)
  const lista = useQuery({ queryKey: [...previsoesKey, busca, pagina], queryFn: () => listarPrevisoes(busca, pagina) })
  function abrir(id: number) { setParams({ id: String(id) }) }

  return <section className="page">
    <PageHeader title="Recebimentos previstos" icon={ClipboardList}>
      <Button iconLeft={<Plus size={16} />} onClick={() => setCriando(true)}>Nova previsão</Button>
    </PageHeader>
    <div className="panel filters">
      <label className="field"><span className="field__label">Buscar por referência ou fornecedor</span>
        <input type="search" className="field__input" value={busca}
          onChange={(e) => { setBusca(e.target.value); setPagina(0) }} />
      </label>
    </div>
    <TablePanel title="Previsões" count={lista.data?.length ?? 0}>
      {lista.isLoading && <p role="status">Carregando previsões…</p>}
      {lista.error && <ErrorState message={lista.error.message} onRetry={() => lista.refetch()} />}
      {lista.data?.length === 0 && <p>Nenhuma previsão nesta página.</p>}
      {Boolean(lista.data?.length) && <table className="table">
        <thead><tr><th>Referência</th><th>Fornecedor</th><th>Data prevista</th><th>Previsto</th><th>Recebido</th>
          <th>Pendente</th><th>Excedente</th><th>Situação</th><th>Ações</th></tr></thead>
        <tbody>{lista.data?.map((p) => <tr key={p.id}>
          <td>{p.referencia}</td><td>{p.fornecedor}</td><td>{formatarDataPrevisao(p.previstaPara)}</td>
          <td>{p.prevista}</td><td>{p.recebida}</td><td>{p.pendente}</td><td>{p.excedente}</td>
          <td>{SITUACOES[p.situacao]}{p.atrasada && <span className="cell-sub field-error">Atrasada</span>}</td>
          <td><Button variant="secondary" size="sm" onClick={() => abrir(p.id)}>Abrir</Button></td>
        </tr>)}</tbody>
      </table>}
    </TablePanel>
    {(pagina > 0 || lista.data?.length === 50) && <div className="filters__actions">
      <Button variant="secondary" disabled={!pagina || lista.isFetching} onClick={() => setPagina(pagina - 1)}>Anterior</Button>
      <span>Página {pagina + 1}</span>
      <Button variant="secondary" disabled={lista.data?.length !== 50 || lista.isFetching} onClick={() => setPagina(pagina + 1)}>Próxima</Button>
    </div>}
    {criando && <NovaPrevisao onClose={() => setCriando(false)} onSuccess={(novoId) => {
      setCriando(false)
      setPagina(0)
      abrir(novoId)
      void cache.invalidateQueries({ queryKey: previsoesKey })
      void cache.invalidateQueries({ queryKey: ['alertas'] })
    }} />}
    {Number.isSafeInteger(id) && id > 0 && <DetalhePrevisaoDialog key={id} id={id} onClose={() => setParams({})} />}
  </section>
}

function NovaPrevisao({ onClose, onSuccess }: { onClose: () => void; onSuccess: (id: number) => void }) {
  const [fornecedor, setFornecedor] = useState<OpcaoEntidade>()
  const [referencia, setReferencia] = useState('')
  const [data, setData] = useState('')
  const [itens, setItens] = useState([{ ...linhaVazia }])
  const produtos = useProdutosParaRecebimento()
  const duplicado = new Set(itens.map((i) => i.produto).filter(Boolean)).size !== itens.filter((i) => i.produto).length
  const salvar = useMutation({
    mutationFn: () => criarPrevisao({ fornecedorId: fornecedor!.id, referencia: referencia.trim(), previstaPara: data,
      itens: itens.map((i) => ({ produtoId: Number(i.produto), quantidade: Number(i.quantidade) })) }),
    onSuccess: (dados) => onSuccess(dados.previsao.id),
  })
  return <Modal open title="Nova previsão de recebimento" size="wide"
    onClose={() => { if (!salvar.isPending) onClose() }}>
    <form className="form" onSubmit={(e) => { e.preventDefault(); if (fornecedor && !duplicado) salvar.mutate() }}>
      <SelecionarEntidade papel="FORNECEDOR" selecionada={fornecedor?.id} nome={fornecedor?.nome ?? ''} onChange={setFornecedor} />
      {fornecedor && <p className="field__hint">Fornecedor selecionado · {fornecedor.nome}</p>}
      <div className="filters">
        <label className="field"><span className="field__label">Referência da previsão</span>
          <input className="field__input" value={referencia} required maxLength={100} onChange={(e) => setReferencia(e.target.value)} />
        </label>
        <label className="field"><span className="field__label">Data prevista</span>
          <input className="field__input" type="date" value={data} required onChange={(e) => setData(e.target.value)} />
        </label>
      </div>
      {produtos.error && <ErrorState message={produtos.error.message} onRetry={() => produtos.refetch()} />}
      {itens.map((item, i) => <div className="filters" key={i}>
        <label className="field"><span className="field__label">Produto</span>
          <select className="field__input" value={item.produto} required onChange={(e) =>
            setItens(itens.map((linha, j) => j === i ? { ...linha, produto: e.target.value } : linha))}>
            <option value="">{produtos.isLoading ? 'Carregando produtos…' : 'Selecione'}</option>
            {produtos.data?.map((p) => <option key={p.id} value={p.id}>{p.codigo} · {p.nome}</option>)}
          </select>
        </label>
        <label className="field"><span className="field__label">Quantidade prevista</span>
          <input className="field__input" type="number" value={item.quantidade} min={1} max={2147483647} required
            onChange={(e) => setItens(itens.map((linha, j) => j === i ? { ...linha, quantidade: e.target.value } : linha))} />
        </label>
        <Button variant="secondary" disabled={itens.length === 1} aria-label={'Remover item ' + (i + 1)}
          onClick={() => setItens(itens.filter((_, j) => j !== i))}><Trash2 size={16} /></Button>
      </div>)}
      {duplicado && <p role="alert" className="field-error">Informe cada produto uma vez por previsão.</p>}
      <div className="filters__actions">
        <Button variant="secondary" disabled={itens.length >= 200} onClick={() => setItens([...itens, { ...linhaVazia }])}>Adicionar item</Button>
        <Button type="submit" disabled={!fornecedor || !referencia.trim() || duplicado} loading={salvar.isPending}>Salvar previsão</Button>
      </div>
      {salvar.error && <p role="alert" className="field-error">{salvar.error.message}</p>}
    </form>
  </Modal>
}

function DetalhePrevisaoDialog({ id, onClose }: { id: number; onClose: () => void }) {
  const { usuario } = useAuth()
  const cache = useQueryClient()
  const [decisao, setDecisao] = useState<DecisaoPrevisao>()
  const [motivo, setMotivo] = useState('')
  const chave = [...previsoesKey, 'detalhe', id] as const
  const detalhe = useQuery({ queryKey: chave, queryFn: () => obterPrevisao(id) })
  const salvar = useMutation({
    mutationFn: (acao: DecisaoPrevisao) => decidirPrevisao(id, acao, motivo.trim()),
    onSuccess: (dados) => {
      setDecisao(undefined)
      cache.setQueryData(chave, dados)
      void cache.invalidateQueries({ queryKey: previsoesKey })
      void cache.invalidateQueries({ queryKey: ['alertas'] })
    },
  })
  const p = detalhe.data?.previsao
  return <Modal open size="wide" title={p ? 'Previsão ' + p.referencia : 'Previsão #' + id}
    onClose={() => { if (!salvar.isPending) onClose() }}>
    {detalhe.isLoading && <p role="status">Carregando previsão…</p>}
    {detalhe.error && <ErrorState message={detalhe.error.message} onRetry={() => detalhe.refetch()} />}
    {p && <div className="form">
      <p><strong>{p.fornecedor}</strong> · {formatarDataPrevisao(p.previstaPara)} · {SITUACOES[p.situacao]}{p.atrasada && ' · Atrasada'}</p>
      {p.motivo && <p className="field__hint">{p.motivo} · {p.decididoPor}</p>}
      <TablePanel title="Saldo por produto" count={detalhe.data?.itens.length ?? 0}>
        <table className="table"><thead><tr><th>SKU</th><th>Previsto</th><th>Recebido</th><th>Pendente</th><th>Excedente</th></tr></thead>
          <tbody>{detalhe.data?.itens.map((i) => <tr key={i.produtoId}>
            <td>{i.codigo}<span className="cell-sub">{i.nome}</span></td>
            <td>{i.prevista}</td><td>{i.recebida}</td><td>{i.pendente}</td><td>{i.excedente}</td>
          </tr>)}</tbody>
        </table>
      </TablePanel>
      <h3 className="panel__title">Notas vinculadas</h3>
      {detalhe.data?.notas.length === 0 && <p className="field__hint">Nenhuma nota vinculada.</p>}
      <ul>{detalhe.data?.notas.map((nota) => <li key={nota.id}>
        {nota.notaFiscal ?? 'Recebimento #' + nota.id} · {formatarDataPrevisao(nota.data)} · {NOTAS[nota.status]}
      </li>)}</ul>
      {previsaoDisponivel(p) && <div className="filters__actions">
        <Link className="btn btn--primary" to={'/recebimentos?previsao=' + id}>Registrar nota</Link>
        {usuario?.perfil === 'SUPERVISOR' && p.situacao !== 'RECEBIDA' && <Button variant="secondary"
          onClick={() => { salvar.reset(); setMotivo(''); setDecisao(p.recebida ? 'ENCERRADA' : 'CANCELADA') }}>
          {p.recebida ? 'Encerrar com diferença' : 'Cancelar previsão'}
        </Button>}
      </div>}
      {decisao && <form className="filters" onSubmit={(e) => { e.preventDefault(); salvar.mutate(decisao) }}>
        <label className="field"><span className="field__label">Motivo da decisão</span>
          <input className="field__input" maxLength={160} required value={motivo} onChange={(e) => setMotivo(e.target.value)} />
        </label>
        <Button type="submit" loading={salvar.isPending} disabled={!motivo.trim()}>Confirmar {decisao === 'ENCERRADA' ? 'encerramento' : 'cancelamento'}</Button>
      </form>}
      {salvar.error && <p role="alert" className="field-error">{salvar.error.message}</p>}
    </div>}
  </Modal>
}
