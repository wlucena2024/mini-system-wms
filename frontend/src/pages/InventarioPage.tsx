import { ClipboardList } from 'lucide-react'
import { useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import type { FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { consultarCiclo, ciclosKey, podeContarCiclo } from '../api/ciclosInventario'
import { get, post } from '../api/client'
import { useAuth } from '../auth/AuthContext'
import { Button } from '../components/Button'
import { SelecionarSaldoLote } from '../components/SelecionarSaldoLote'
import { PageHeader } from '../components/PageHeader'
import { TablePanel } from '../components/TablePanel'
import { useSaldosEstoque } from '../hooks/useConsultasOperacionais'

interface Registro {
  id: number
  enderecoId: number | null
  codigoLote?: string | null
  produtoCodigo: string
  produtoNome: string
  unidade: string
  saldoAnterior: number | null
  quantidadeContada: number | null
  aguardaRecontagem?: boolean
  quantidadeRecontada?: number | null
  recontadoPor?: string | null
  motivo: string
  contadoPor: string
  contadoEm: string
  aprovadoPor: string | null
  canceladoEm: string | null
}

const BASE = '/inventarios'

export function InventarioPage() {
  const { usuario } = useAuth()
  const cache = useQueryClient()
  const [pagina, setPagina] = useState(0)
  const [params, setParams] = useSearchParams()
  const cicloParam = Number(params.get('ciclo'))
  const temCiclo = Number.isSafeInteger(cicloParam) && cicloParam > 0
  const ciclo = useQuery({ queryKey: [...ciclosKey, 'tarefa', cicloParam], enabled: temCiclo,
    queryFn: () => consultarCiclo(cicloParam) })
  const contagemId = Number(params.get('contagem'))
  const consultaDireta = Number.isSafeInteger(contagemId) && contagemId > 0
  const [produtoId, selecionar] = useState('')
  const [quantidade, contar] = useState('')
  const [motivo, justificar] = useState('')
  const [saldoLote, setSaldoLote] = useState('')
  const [endereco, setEndereco] = useState('')
  const enderecos = useQuery({ queryKey: ['enderecos', 'cadastro'],
    queryFn: () => get<{ id: number; codigo: string }[]>('/enderecos') })
  const produtos = useSaldosEstoque()
  const controlaLote = produtos.data?.find((p) => String(p.id) === produtoId)?.controlaLote
  const registros = useQuery({
    queryKey: ['inventarios', consultaDireta ? { contagemId } : { pagina }],
    queryFn: async () => consultaDireta ? [await get<Registro>(BASE + '/' + contagemId)] : get<Registro[]>(BASE, { pagina }),
  })
  const salvar = useMutation({
    mutationFn: (dados: { produtoId: number; quantidade: number; motivo: string; enderecoId: number | null; saldoLoteId?: number; cicloId?: number }) =>
      post<Registro>(BASE, dados),
    onSuccess: (registro) => {
      if (temCiclo) setParams({ contagem: String(registro.id) }, { replace: true })
      void cache.invalidateQueries({ queryKey: ciclosKey })
      contar('')
      justificar('')
      setPagina(0)
      void cache.invalidateQueries({ queryKey: ['inventarios'] })
      void cache.invalidateQueries({ queryKey: ['alertas'] })
    },
  })
  const decidir = useMutation({
    mutationFn: ({ id, acao }: { id: number; acao: 'aprovar' | 'cancelar' }) =>
      post<Registro>(BASE + '/' + id + '/' + acao),
    onSuccess: () => void cache.invalidateQueries(),
  })

  function registrar(evento: FormEvent<HTMLFormElement>) {
    evento.preventDefault()
    decidir.reset()
    const tarefa = ciclo.data
    if (temCiclo && (!tarefa || !podeContarCiclo(tarefa, usuario))) return
    salvar.mutate({ produtoId: tarefa?.produtoId ?? Number(produtoId), quantidade: Number(quantidade), motivo: motivo.trim(),
      enderecoId: tarefa ? tarefa.enderecoId : !controlaLote && endereco ? Number(endereco) : null,
      saldoLoteId: tarefa ? tarefa.saldoLoteId ?? undefined : controlaLote ? Number(saldoLote) : undefined,
      cicloId: tarefa?.id })
  }

  return (
    <section className="page">
      <PageHeader title="Inventário" icon={ClipboardList}>
        {consultaDireta && <Link to="/estoque/inventario" className="btn btn--secondary">Ver todas as contagens</Link>}
      </PageHeader>
      {temCiclo && <div className="panel">
        <Link to="/estoque/inventario/ciclos">Voltar ao inventário cíclico</Link>
        {ciclo.isLoading && <p role="status">Carregando tarefa…</p>}
        {ciclo.error && <p role="alert">{ciclo.error.message}</p>}
        {ciclo.data && <p>{ciclo.data.sku} · {ciclo.data.produto}
          {ciclo.data.lote && ' · Lote ' + ciclo.data.lote}{ciclo.data.endereco && ' · ' + ciclo.data.endereco}</p>}
        {ciclo.data && !podeContarCiclo(ciclo.data, usuario) && <p>Esta tarefa está indisponível para contagem por sua conta.</p>}
      </div>}
      {(!temCiclo || (ciclo.data && podeContarCiclo(ciclo.data, usuario))) && <form className="filters" onSubmit={registrar}>
        {!temCiclo && <><div className="field">
          <label className="field__label" htmlFor="contagem-produto">Produto</label>
          <select required id="contagem-produto" className="field__input" value={produtoId}
            onChange={(evento) => { selecionar(evento.target.value); setSaldoLote(''); setEndereco('') }}>
            <option value="">Selecione</option>
            {produtos.data?.map((produto) => (
              <option key={produto.id} value={produto.id}>{produto.codigo} — {produto.nome}</option>
            ))}
          </select>
        </div>
        {controlaLote ? <SelecionarSaldoLote key={produtoId} produtoId={Number(produtoId)} value={saldoLote}
          onChange={setSaldoLote} modo="contagem" /> : <label className="field">
          <span className="field__label">Posição</span>
          <select className="field__input" value={endereco} onChange={(e) => setEndereco(e.target.value)}>
            <option value="">Produto inteiro</option>
            {enderecos.data?.map((item) => <option key={item.id} value={item.id}>{item.codigo}</option>)}
          </select>
        </label>}</>}
        <div className="field">
          <label className="field__label" htmlFor="contagem-quantidade">Quantidade física na unidade base</label>
          <input required id="contagem-quantidade" className="field__input" type="number" min={0} max={2147483647}
            value={quantidade} onChange={(evento) => contar(evento.target.value)} />
        </div>
        <div className="field">
          <label className="field__label" htmlFor="contagem-motivo">Motivo</label>
          <input required id="contagem-motivo" className="field__input" maxLength={160}
            value={motivo} onChange={(evento) => justificar(evento.target.value)} />
        </div>
        <Button type="submit" disabled={salvar.isPending || !motivo.trim() || (!temCiclo && controlaLote && !saldoLote)}>Registrar contagem</Button>
      </form>}
      {(salvar.error || decidir.error || produtos.error || registros.error) && (
        <p role="alert" className="state--error">
          {(salvar.error ?? decidir.error ?? produtos.error ?? registros.error)?.message}
        </p>
      )}
      <TablePanel title="Contagens registradas" count={registros.data?.length ?? 0}>
        <table className="table">
          <thead>
            <tr><th>Produto</th><th>Saldo anterior</th><th>Contado</th><th>Diferença</th>
              <th>Motivo e responsável</th><th>Decisão</th></tr>
          </thead>
          <tbody>
            {registros.data?.map((registro) => (
              <tr key={registro.id}>
                <td>{registro.produtoCodigo} — {registro.produtoNome}
                  {registro.codigoLote && <span className="cell-sub">Lote {registro.codigoLote}{!registro.enderecoId && ' · Sem endereço'}</span>}
                  {registro.enderecoId && <span className="cell-sub">
                    {enderecos.data?.find((item) => item.id === registro.enderecoId)?.codigo ?? 'Endereço #' + registro.enderecoId}
                  </span>}
                </td>
                <td>{registro.saldoAnterior === null ? '—' : `${registro.saldoAnterior} ${registro.unidade}`}</td>
                <td>{registro.quantidadeContada === null ? '—' : `${registro.quantidadeContada} ${registro.unidade}`}
                  {registro.quantidadeRecontada != null && <span className="cell-sub">Recontagem {registro.quantidadeRecontada} · {registro.recontadoPor}</span>}
                </td>
                <td>{registro.saldoAnterior === null || registro.quantidadeContada === null ? '—'
                  : (registro.quantidadeRecontada ?? registro.quantidadeContada) - registro.saldoAnterior}</td>
                <td>{registro.motivo}<br />{registro.contadoPor} · {new Date(registro.contadoEm).toLocaleString('pt-BR')}</td>
                <td>
                  {registro.aprovadoPor ? 'Aprovada por ' + registro.aprovadoPor : registro.canceladoEm ? 'Cancelada'
                    : registro.aguardaRecontagem ? 'Aguardando recontagem' : 'Pendente'}
                  {!registro.aprovadoPor && !registro.canceladoEm && usuario?.perfil === 'SUPERVISOR' && (
                    <div className="filters__actions">
                      <Button type="button" disabled={decidir.isPending || registro.aguardaRecontagem}
                        onClick={() => decidir.mutate({ id: registro.id, acao: 'aprovar' })}>Aprovar</Button>
                      <Button type="button" variant="secondary" disabled={decidir.isPending}
                        onClick={() => decidir.mutate({ id: registro.id, acao: 'cancelar' })}>Cancelar</Button>
                    </div>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
        {registros.isLoading && <p role="status">Carregando contagens…</p>}
        {registros.data?.length === 0 && <p>Nenhuma contagem nesta página.</p>}
      </TablePanel>
      {!consultaDireta && <div className="filters__actions">
        <Button type="button" variant="secondary" disabled={pagina === 0}
          onClick={() => setPagina(pagina - 1)}>Anterior</Button>
        <Button type="button" variant="secondary" disabled={registros.data?.length !== 50}
          onClick={() => setPagina(pagina + 1)}>Próxima</Button>
      </div>}
    </section>
  )
}
