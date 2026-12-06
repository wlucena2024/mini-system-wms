import { Link, useSearchParams } from 'react-router-dom'
import { useState } from 'react'
import type { FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Boxes } from 'lucide-react'
import { get, postIdempotente } from '../api/client'
import { useAuth } from '../auth/AuthContext'
import { Button } from '../components/Button'
import { EtiquetaImprimivel } from '../components/EtiquetaVolume'
import { ErrorState } from '../components/ErrorState'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { TablePanel } from '../components/TablePanel'
import { useSaldosEstoque } from '../hooks/useConsultasOperacionais'

interface Saldo {
  saldoId: number
  loteId: number
  bloqueado: boolean
  sku: string
  produto: string
  lote: string
  validade: string
  enderecoId: number | null
  endereco: string | null
  quantidade: number
  reservado: number
}

interface Movimento {
  id: number
  sku: string
  lote: string
  endereco: string | null
  quantidade: number
  tipo: string
  documentoId: number | null
  ocorridoEm: string
  motivo: string | null
}

const tipos: Record<string, string> = {
  RECEBIMENTO: 'Recebimento',
  EXPEDICAO: 'Expedição',
  ESTORNO_EXPEDICAO: 'Estorno de expedição',
  ESTORNO_RECEBIMENTO: 'Estorno de recebimento',
  SAIDA_PEDIDO: 'Venda direta',
  ESTORNO_PEDIDO: 'Estorno de venda',
  TRANSFERENCIA_POSICAO: 'Mudança de posição',
  BAIXA: 'Baixa de estoque',
  AJUSTE: 'Ajuste de inventário',
  CARGA_INICIAL: 'Carga inicial',
  QUARENTENA_AVARIA: 'Avaria em quarentena',
  REINTEGRACAO_AVARIA: 'Reintegração de avaria',
  REINTEGRACAO_DEVOLUCAO: 'Reintegração de devolução',
  ENVIO_TRANSFERENCIA: 'Envio de transferência',
  RECEBIMENTO_TRANSFERENCIA: 'Recebimento de transferência',
}

const dataLocal = (iso: string) => iso.slice(0, 10).split('-').reverse().join('/')

export function LotesEstoquePage() {
  const cache = useQueryClient()
  const [params] = useSearchParams()
  const saldoParam = Number(params.get('saldo'))
  const saldoDireto = Number.isSafeInteger(saldoParam) && saldoParam > 0 ? saldoParam : null
  const { usuario } = useAuth()
  const produtos = useSaldosEstoque()
  const [produto, setProduto] = useState('')
  const [historico, setHistorico] = useState(false)
  const [pagina, setPagina] = useState(0)
  const [acao, setAcao] = useState<{ tipo: 'movimentar' | 'baixar'; saldo: Saldo } | null>(null)
  const [etiqueta, setEtiqueta] = useState<Saldo | null>(null)
  const [destino, setDestino] = useState('')
  const [quantidade, setQuantidade] = useState('1')
  const [motivo, setMotivo] = useState('')
  const hoje = new Intl.DateTimeFormat('sv-SE', { timeZone: 'America/Sao_Paulo' }).format(new Date())

  const saldos = useQuery({
    queryKey: ['lotes', 'saldos', produto, pagina, saldoDireto],
    enabled: !historico,
    queryFn: async () => saldoDireto ? [await get<Saldo>('/lotes/' + saldoDireto)]
      : get<Saldo[]>('/lotes', { produtoId: produto || undefined, pagina }),
  })
  const movimentos = useQuery({
    queryKey: ['lotes', 'historico', pagina],
    enabled: historico,
    queryFn: () => get<Movimento[]>('/lotes/historico', { pagina }),
  })
  const enderecos = useQuery({
    queryKey: ['enderecos', 'cadastro'],
    enabled: acao?.tipo === 'movimentar',
    queryFn: () => get<{ id: number; codigo: string }[]>('/enderecos'),
  })
  const operacao = useMutation({
    mutationFn: (registro: NonNullable<typeof acao>) => postIdempotente<void>(
      '/lotes/' + registro.tipo,
      {
        saldoId: registro.saldo.saldoId,
        quantidade: Number(quantidade),
        motivo: motivo.trim(),
        ...(registro.tipo === 'movimentar' ? { destinoId: destino ? Number(destino) : null } : {}),
      },
    ),
    onSuccess: async () => {
      setAcao(null)
      await Promise.all([
        cache.invalidateQueries({ queryKey: ['lotes'] }),
        cache.invalidateQueries({ queryKey: ['enderecos'] }),
        cache.invalidateQueries({ queryKey: ['produtos'] }),
        cache.invalidateQueries({ queryKey: ['alertas'] }),
      ])
    },
  })

  function abrir(tipo: NonNullable<typeof acao>['tipo'], saldo: Saldo) {
    operacao.reset()
    setDestino(saldo.enderecoId?.toString() ?? '')
    setQuantidade('1')
    setMotivo('')
    setAcao({ tipo, saldo })
  }

  function confirmar(evento: FormEvent) {
    evento.preventDefault()
    if (acao) operacao.mutate(acao)
  }

  const consulta = historico ? movimentos : saldos
  const quantidadeLinhas = consulta.data?.length ?? 0

  return (
    <section className="page">
      <PageHeader title="Lotes e validade" icon={Boxes}
        description="Consulte o saldo por lote, armazene em uma posição e acompanhe as movimentações." highlight>
        {saldoDireto && <Link className="btn btn--secondary" to="/estoque/lotes">Ver todos os lotes</Link>}
      </PageHeader>
      {etiqueta && <EtiquetaImprimivel titulo="Etiqueta de lote na posição" descricao={`${etiqueta.sku} · Lote ${etiqueta.lote}`}
        detalhe={`${etiqueta.endereco ?? 'Sem endereço'} · Validade ${dataLocal(etiqueta.validade)}`}
        codigo={'L' + etiqueta.saldoId} onClose={() => setEtiqueta(null)} />}
      <div className="panel filters">
        <Button variant={historico ? 'secondary' : 'primary'} aria-pressed={!historico}
          onClick={() => { setHistorico(false); setPagina(0) }}>Saldos</Button>
        <Button variant={historico ? 'primary' : 'secondary'} aria-pressed={historico}
          onClick={() => { setHistorico(true); setPagina(0) }}>Histórico</Button>
        {!historico && !saldoDireto && <label className="field">
          <span className="field__label">Produto</span>
          <select className="field__input" value={produto} onChange={(e) => { setProduto(e.target.value); setPagina(0) }}>
            <option value="">Todos os produtos</option>
            {produtos.data?.map((p) => <option key={p.id} value={p.id}>{p.codigo} · {p.nome}</option>)}
          </select>
        </label>}
      </div>
      {!historico && produtos.isError && <ErrorState message="Não foi possível carregar o filtro de produtos."
        onRetry={() => produtos.refetch()} />}
      <TablePanel title={historico ? 'Movimentações de lotes' : 'Saldos por lote e posição'} count={quantidadeLinhas}>
        {consulta.isError && <ErrorState message={consulta.error.message} onRetry={() => consulta.refetch()} />}
        {consulta.isLoading && <p className="field__hint" role="status">Carregando lotes…</p>}
        {consulta.isSuccess && quantidadeLinhas === 0 && <p className="field__hint">Nenhum lote nesta página.</p>}
        {historico ? (
          <table className="table">
            <thead><tr><th>Data</th><th>SKU</th><th>Lote</th><th>Posição</th><th>Operação</th><th>Unidades</th></tr></thead>
            <tbody>{movimentos.data?.map((m) => <tr key={m.id}>
              <td>{dataLocal(m.ocorridoEm)} {m.ocorridoEm.slice(11, 16)}</td><td>{m.sku}</td><td>{m.lote}</td>
              <td>{m.endereco ?? 'Sem endereço'}</td><td>{tipos[m.tipo] ?? m.tipo}
                {(m.documentoId || m.motivo) && <span className="cell-sub">
                  {[m.documentoId ? '#' + m.documentoId : null, m.motivo].filter(Boolean).join(' · ')}
                </span>}
              </td><td>{m.quantidade > 0 ? '+' : ''}{m.quantidade}</td>
            </tr>)}</tbody>
          </table>
        ) : (
          <table className="table">
            <thead><tr><th>Produto</th><th>Lote</th><th>Validade</th><th>Posição</th><th>Físico</th>
              <th>Reservado</th><th>Sem reserva</th><th>Ações</th></tr></thead>
            <tbody>{saldos.data?.map((saldo) => {
              const livres = saldo.quantidade - saldo.reservado
              return <tr key={saldo.saldoId}>
                <td>{saldo.sku}<span className="cell-sub">{saldo.produto}</span></td><td><Link to={'/estoque/lotes/rastreabilidade?id=' + saldo.loteId}>{saldo.lote}</Link>
                  {saldo.bloqueado && <span className="cell-sub field-error">Bloqueado</span>}</td>
                <td>{dataLocal(saldo.validade)}
                  {saldo.validade < hoje && <span className="field-error cell-sub">Vencido</span>}
                  {saldo.validade === hoje && <span className="cell-sub">Vence hoje</span>}
                  {saldo.validade > hoje && (Date.parse(saldo.validade) - Date.parse(hoje)) / 86400000 <= 30 &&
                    <span className="cell-sub">Vence em até 30 dias</span>}
                </td><td>{saldo.endereco ?? 'Sem endereço'}</td><td>{saldo.quantidade}</td>
                <td>{saldo.reservado}</td><td>{livres}</td>
                <td><div className="filters__actions">
                  <Button variant="secondary" disabled={saldo.quantidade < 1} onClick={() => setEtiqueta(saldo)}>Etiqueta</Button>
                  <Button variant="secondary" disabled={livres < 1} onClick={() => abrir('movimentar', saldo)}>Mover</Button>
                  {usuario?.perfil === 'SUPERVISOR' && <Button variant="secondary" disabled={livres < 1}
                    onClick={() => abrir('baixar', saldo)}>Baixar</Button>}
                </div></td>
              </tr>
            })}</tbody>
          </table>
        )}
        <div className="filters__actions">
          <Button variant="secondary" disabled={!pagina || consulta.isFetching} onClick={() => setPagina(pagina - 1)}>Anterior</Button>
          <span>Página {pagina + 1}</span>
          <Button variant="secondary" disabled={quantidadeLinhas < 50 || consulta.isFetching}
            onClick={() => setPagina(pagina + 1)}>Próxima</Button>
        </div>
      </TablePanel>
      {acao && <Modal open title={(acao.tipo === 'baixar' ? 'Baixar lote ' : 'Mover lote ') + acao.saldo.lote}
        onClose={() => { if (!operacao.isPending) setAcao(null) }}>
        <form className="form" onSubmit={confirmar}>
          {acao.tipo === 'movimentar' && <label className="field">
            <span className="field__label">Posição de destino</span>
            <select className="field__input" value={destino} disabled={enderecos.isLoading || operacao.isPending}
              onChange={(e) => setDestino(e.target.value)}>
              <option value="">Sem endereço</option>
              {enderecos.data?.map((e) => <option key={e.id} value={e.id}>{e.codigo}</option>)}
            </select>
          </label>}
          {acao.tipo === 'movimentar' && enderecos.isError && <ErrorState message={enderecos.error.message}
            onRetry={() => enderecos.refetch()} />}
          <label className="field">
            <span className="field__label">Quantidade</span>
            <input className="field__input" type="number" required min={1}
              max={acao.saldo.quantidade - acao.saldo.reservado} value={quantidade}
              onChange={(e) => setQuantidade(e.target.value)} />
          </label>
          <label className="field">
            <span className="field__label">Motivo</span>
            <input className="field__input" required maxLength={160} value={motivo} onChange={(e) => setMotivo(e.target.value)} />
          </label>
          {operacao.isError && <p className="field-error" role="alert">{operacao.error.message}</p>}
          <Button variant="primary" type="submit" loading={operacao.isPending} disabled={!motivo.trim()
            || (acao.tipo === 'movimentar' && destino === (acao.saldo.enderecoId?.toString() ?? ''))}>
            {acao.tipo === 'baixar' ? 'Confirmar baixa' : 'Confirmar movimentação'}
          </Button>
        </form>
      </Modal>}
    </section>
  )
}

