import { TablePanel } from '../components/TablePanel'
import { PageHeader } from '../components/PageHeader'
import { ArrowLeftRight } from 'lucide-react'
import { useMemo, useState } from 'react'
import type { FormEvent } from 'react'
import { useSearchParams } from 'react-router-dom'
import type { ListarMovimentacoesFiltro } from '../api/movimentacoes'
import type { MovimentacaoResponse, TipoMovimentacao } from '../api/types'
import { Button } from '../components/Button'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { Spinner } from '../components/Spinner'
import { StatusBadge } from '../components/StatusBadge'
import { useMovimentacoes } from '../hooks/useMovimentacoes'

const TIPO_OPTIONS: TipoMovimentacao[] = [
  'ENTRADA',
  'SAIDA',
  'ESTORNO_RECEBIMENTO',
  'ESTORNO_EXPEDICAO',
  'RESERVA',
  'LIBERACAO_RESERVA',
]

const TIPO_LABEL: Record<TipoMovimentacao, string> = {
  ENTRADA: 'Entrada',
  SAIDA: 'Saída',
  ESTORNO_RECEBIMENTO: 'Estorno de recebimento',
  ESTORNO_EXPEDICAO: 'Estorno de expedição',
  RESERVA: 'Reserva',
  LIBERACAO_RESERVA: 'Liberação de reserva',
}

interface FiltroState {
  tipo: '' | TipoMovimentacao
  produtoId: string
  transacaoId: string
  inicio: string
  fim: string
  origemTipo: string
  documento: string
}

/** Formata a dataHora ISO em pt-BR, caindo no valor cru se não parsear. */
function formatDataHora(valor: string): string {
  const data = new Date(valor)
  if (Number.isNaN(data.getTime())) {
    return valor
  }
  return data.toLocaleString('pt-BR')
}

/** Trunca o transacaoId para exibição, preservando o valor completo no title. */
function truncarTransacao(id: string): string {
  return id.length > 8 ? `${id.slice(0, 8)}…` : id
}

function origemLabel(mov: MovimentacaoResponse): string {
  if (!mov.origemTipo && !mov.origemNumero) {
    return '-'
  }
  if (mov.origemTipo && mov.origemNumero) {
    return `${mov.origemTipo} ${mov.origemNumero}`
  }
  return mov.origemTipo ?? mov.origemNumero ?? '-'
}

export function MovimentacoesPage() {
  const [searchParams, setSearchParams] = useSearchParams()
  const [pagina, setPagina] = useState(0)

  // Filtros inicializados a partir da querystring (ex.: ?produtoId=).
  const [filtro, setFiltro] = useState<FiltroState>(() => ({
    tipo: (searchParams.get('tipo') as FiltroState['tipo']) ?? '',
    produtoId: searchParams.get('produtoId') ?? '',
    transacaoId: searchParams.get('transacaoId') ?? '',
    inicio: searchParams.get('inicio') ?? '',
    fim: searchParams.get('fim') ?? '',
    origemTipo: searchParams.get('origemTipo') ?? '',
    documento: searchParams.get('documento') ?? '',
  }))

  const listarFiltro: ListarMovimentacoesFiltro = useMemo(() => {
    const produtoId = filtro.produtoId.trim()
    return {
      tipo: filtro.tipo === '' ? undefined : filtro.tipo,
      produtoId: produtoId ? Number(produtoId) : undefined,
      transacaoId: filtro.transacaoId.trim() ? filtro.transacaoId.trim() : undefined,
      inicio: filtro.inicio.trim() ? filtro.inicio.trim() : undefined,
      fim: filtro.fim.trim() ? filtro.fim.trim() : undefined,
      origemTipo: filtro.origemTipo.trim() ? filtro.origemTipo.trim() : undefined,
      documento: filtro.documento.trim(),
      pagina,
    }
  }, [filtro, pagina])

  const query = useMovimentacoes(listarFiltro)

  function applyFiltro(event: FormEvent) {
    event.preventDefault()
    const next = new URLSearchParams()
    if (filtro.tipo) next.set('tipo', filtro.tipo)
    if (filtro.produtoId.trim()) next.set('produtoId', filtro.produtoId.trim())
    if (filtro.transacaoId.trim()) next.set('transacaoId', filtro.transacaoId.trim())
    if (filtro.inicio.trim()) next.set('inicio', filtro.inicio.trim())
    if (filtro.fim.trim()) next.set('fim', filtro.fim.trim())
    if (filtro.origemTipo.trim()) next.set('origemTipo', filtro.origemTipo.trim())
    if (filtro.documento.trim()) next.set('documento', filtro.documento.trim())
    setPagina(0)
    setSearchParams(next)
  }

  function limparFiltro() {
    setFiltro({
      tipo: '',
      produtoId: '',
      transacaoId: '',
      inicio: '',
      fim: '',
      origemTipo: '',
      documento: '',
    })
    setPagina(0)
    setSearchParams(new URLSearchParams())
  }

  return (
    <section className="page">
      <PageHeader title="Movimentações" icon={ArrowLeftRight} />

      {/* ---------- Filtros ---------- */}
      <form className="filters" onSubmit={applyFiltro}>
        <div className="field">
          <label className="field__label" htmlFor="mov-tipo">
            Tipo
          </label>
          <select
            id="mov-tipo"
            className="field__input"
            value={filtro.tipo}
            onChange={(e) =>
              setFiltro((f) => ({ ...f, tipo: e.target.value as FiltroState['tipo'] }))
            }
          >
            <option value="">Todos</option>
            {TIPO_OPTIONS.map((tipo) => (
              <option key={tipo} value={tipo}>
                {TIPO_LABEL[tipo]}
              </option>
            ))}
          </select>
        </div>
        <div className="field">
          <label className="field__label" htmlFor="mov-produto">
            Produto (ID)
          </label>
          <input
            id="mov-produto"
            className="field__input"
            type="number"
            min={1}
            value={filtro.produtoId}
            onChange={(e) => setFiltro((f) => ({ ...f, produtoId: e.target.value }))}
          />
        </div>
        <div className="field">
          <label className="field__label" htmlFor="mov-transacao">
            Transação
          </label>
          <input
            id="mov-transacao"
            className="field__input"
            type="text"
            value={filtro.transacaoId}
            onChange={(e) => setFiltro((f) => ({ ...f, transacaoId: e.target.value }))}
          />
        </div>
        <div className="field">
          <label className="field__label" htmlFor="mov-inicio">
            Início
          </label>
          <input
            id="mov-inicio"
            className="field__input"
            type="date"
            value={filtro.inicio}
            onChange={(e) => setFiltro((f) => ({ ...f, inicio: e.target.value }))}
          />
        </div>
        <div className="field">
          <label className="field__label" htmlFor="mov-fim">
            Fim
          </label>
          <input
            id="mov-fim"
            className="field__input"
            type="date"
            value={filtro.fim}
            onChange={(e) => setFiltro((f) => ({ ...f, fim: e.target.value }))}
          />
        </div>
        <div className="field">
          <label className="field__label" htmlFor="mov-origem">
            Origem
          </label>
          <input
            id="mov-origem"
            className="field__input"
            type="text"
            value={filtro.origemTipo}
            onChange={(e) => setFiltro((f) => ({ ...f, origemTipo: e.target.value }))}
          />
        </div>
        <div className="filters__actions">
          <Button type="submit" variant="primary">
            Filtrar
          </Button>
          <Button type="button" variant="secondary" onClick={limparFiltro}>
            Limpar
          </Button>
        </div>
        <div className="field">
          <label className="field__label" htmlFor="mov-documento">Nota fiscal, pedido ou origem</label>
          <input id="mov-documento" className="field__input" value={filtro.documento}
            onChange={(e) => { setPagina(0); setFiltro((f) => ({ ...f, documento: e.target.value })) }} />
        </div>
      </form>

      {/* ---------- Listagem ---------- */}
      {query.isLoading && <Spinner label="Carregando movimentações..." />}

      {query.isError && (
        <ErrorState
          message="Não foi possível carregar as movimentações."
          onRetry={() => query.refetch()}
        />
      )}
      <div className="filters__actions">
        <Button type="button" variant="secondary" disabled={pagina === 0}
          onClick={() => setPagina(pagina - 1)}>Anterior</Button>
        <Button type="button" variant="secondary" disabled={query.data?.length !== 100}
          onClick={() => setPagina(pagina + 1)}>Próxima</Button>
      </div>

      {query.isSuccess && query.data.length === 0 && (
        <EmptyState
          title="Nenhuma movimentação"
          message="Nenhuma movimentação encontrada para os filtros atuais."
        />
      )}

      {query.isSuccess && query.data.length > 0 && (
        <TablePanel title="Histórico de movimentações" count={query.data.length}>
          <table className="table">
            <thead>
              <tr>
                <th>Data/Hora</th>
                <th>Tipo</th>
                <th>Produto</th>
                <th className="table__num">Quantidade</th>
                <th>Origem</th>
                <th>Transação</th>
                <th>Observação</th>
              </tr>
            </thead>
            <tbody>
              {query.data.map((mov) => (
                <tr key={mov.id}>
                  <td>{formatDataHora(mov.dataHora)}</td>
                  <td>
                    <StatusBadge status={mov.tipo} />
                  </td>
                  <td>
                    {mov.produtoCodigo} - {mov.produtoNome}
                  </td>
                  <td className="table__num">{mov.quantidade}</td>
                  <td>{origemLabel(mov)}</td>
                  <td title={mov.transacaoId}>{truncarTransacao(mov.transacaoId)}</td>
                  <td>{mov.observacao || '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </TablePanel>
      )}
    </section>
  )
}
