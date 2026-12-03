import { useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeftRight } from 'lucide-react'
import { get, post, postIdempotente } from '../api/client'
import { useAuth } from '../auth/AuthContext'
import { Button } from '../components/Button'
import { SelecionarSaldoLote } from '../components/SelecionarSaldoLote'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { TablePanel } from '../components/TablePanel'
import { useSaldosEstoque } from '../hooks/useConsultasOperacionais'

interface Transferencia {
  id: number; origem: string; destino: string; sku: string; quantidade: number; recebida: number
  podeReceber: boolean; enviadaEm: string; encerradaEm: string | null; divergencia: string | null
  codigoLote?: string | null; validade?: string | null
}
interface Parcela { quantidade: number; recebidoEm: string; usuario: string }

const BASE = '/transferencias'

export function TransferenciasPage() {
  const cache = useQueryClient()
  const { usuario } = useAuth()
  const produtos = useSaldosEstoque()
  const [params, setParams] = useSearchParams()
  const [produto, setProduto] = useState(params.get('produto') ?? '')
  const [destinoId, setDestinoId] = useState(params.get('destino') ?? '')
  const [quantidadeEnvio, setQuantidadeEnvio] = useState(params.get('quantidade') ?? '')
  const [saldoLote, setSaldoLote] = useState('')
  const controlaLote = produtos.data?.find((p) => String(p.id) === produto)?.controlaLote
  const [pagina, setPagina] = useState(0)
  const [selecionada, setSelecionada] = useState<number | null>(null)
  const destinos = useQuery({ queryKey: ['transferencias', 'destinos'],
    queryFn: () => get<{ id: number; nome: string }[]>(BASE + '/destinos') })
  const lista = useQuery({ queryKey: ['transferencias', pagina], queryFn: () => get<Transferencia[]>(BASE, { pagina }) })
  const parcelas = useQuery({ queryKey: ['transferencias', 'parcelas', selecionada], enabled: selecionada !== null,
    queryFn: () => get<Parcela[]>(BASE + '/' + selecionada + '/recebimentos') })
  const enviar = useMutation({
    mutationFn: (envio: { produtoId: number; destinoId: number; quantidade: number; saldoLoteId?: number }) => postIdempotente<number>(BASE, envio),
    onSuccess: () => { setPagina(0); void cache.invalidateQueries() },
  })
  const receber = useMutation({
    mutationFn: ({ id, quantidade, codigoLote }: { id: number; quantidade: number; codigoLote?: string }) =>
      postIdempotente<number>(BASE + '/' + id + '/receber', { quantidade, codigoLote }),
    onSuccess: () => cache.invalidateQueries(),
  })
  const encerrar = useMutation({
    mutationFn: ({ id, motivo }: { id: number; motivo: string }) => post<void>(BASE + '/' + id + '/encerrar-divergencia', { motivo }),
    onSuccess: () => cache.invalidateQueries(),
  })
  const erro = produtos.error ?? destinos.error ?? lista.error ?? enviar.error ?? receber.error ?? encerrar.error
  const ativa = lista.data?.find((t) => t.id === selecionada)
  return (
    <section className="page">
      <PageHeader title="Transferências" icon={ArrowLeftRight} description="Envie, receba e confira o saldo em trânsito." highlight />
      {erro && <p role="alert" className="field-error">{erro.message}</p>}
      <form className="panel filters" onSubmit={(e) => {
        e.preventDefault()
        const form = e.currentTarget
        const dados = new FormData(form)
        enviar.mutate({ produtoId: Number(dados.get('produto')), destinoId: Number(dados.get('destino')),
          quantidade: Number(dados.get('quantidade')), saldoLoteId: controlaLote ? Number(saldoLote) : undefined },
        { onSuccess: () => { form.reset(); setProduto(''); setSaldoLote(''); setDestinoId(''); setQuantidadeEnvio(''); setParams({}) } })
      }}>
        <label className="field"><span className="field__label">Destino</span>
          <select className="field__input" name="destino" value={destinoId} required onChange={(e) => setDestinoId(e.target.value)}>
            <option value="">Selecione</option>
            {destinos.data?.map((u) => <option key={u.id} value={u.id}>{u.nome}</option>)}
          </select>
        </label>
        <label className="field"><span className="field__label">Produto</span>
          <select className="field__input" name="produto" value={produto} required
            onChange={(e) => { setProduto(e.target.value); setSaldoLote('') }}>
            <option value="">Selecione</option>
            {produtos.data?.filter((p) => p.saldoDisponivel > 0).map((p) =>
              <option key={p.id} value={p.id}>{p.codigo} · {p.nome} · {p.saldoDisponivel} disponíveis</option>)}
          </select>
        </label>
        {controlaLote && <SelecionarSaldoLote key={produto} produtoId={Number(produto)} value={saldoLote}
          onChange={setSaldoLote} modo="transferencia" />}
        <label className="field"><span className="field__label">Quantidade</span>
          <input className="field__input" name="quantidade" value={quantidadeEnvio} type="number" min={1} max={2147483647}
            required onChange={(e) => setQuantidadeEnvio(e.target.value)} />
        </label>
        <Button type="submit" loading={enviar.isPending} disabled={!destinos.data?.length || (controlaLote && !saldoLote)}>Enviar transferência</Button>
        {destinos.data?.length === 0 && <p className="field__hint">A administração geral habilita os vínculos entre unidades.</p>}
      </form>
      <TablePanel title="Envios e recebimentos" count={lista.data?.length ?? 0}>
        <table className="table"><thead><tr><th>ID</th><th>Origem e destino</th><th>SKU</th><th>Enviado</th>
          <th>Recebido</th><th>Em trânsito</th><th>Situação</th><th>Ações</th></tr></thead>
          <tbody>{lista.data?.map((t) => <tr key={t.id}>
            <td>#{t.id}</td><td>{t.origem} → {t.destino}</td><td>{t.sku}{t.codigoLote && <span className="cell-sub">Lote {t.codigoLote}</span>}</td><td>{t.quantidade}</td><td>{t.recebida}</td>
            <td>{t.encerradaEm ? 0 : t.quantidade - t.recebida}</td>
            <td>{t.divergencia ? 'Encerrada com diferença' : t.encerradaEm ? 'Recebida' : 'Em trânsito'}</td>
            <td><Button variant="secondary" size="sm" onClick={() => setSelecionada(t.id)}>Abrir</Button></td>
          </tr>)}</tbody>
        </table>
        {lista.data?.length === 0 && <p>Nenhuma transferência registrada.</p>}
      </TablePanel>
      <div className="filters__actions">
        <Button variant="secondary" disabled={pagina === 0} onClick={() => setPagina(pagina - 1)}>Anterior</Button>
        <Button variant="secondary" disabled={lista.data?.length !== 50} onClick={() => setPagina(pagina + 1)}>Próxima</Button>
      </div>
      {ativa && <Modal open title={'Transferência #' + ativa.id} onClose={() => setSelecionada(null)} size="wide">
        <p>{ativa.sku} · {ativa.origem} → {ativa.destino}</p>
        {ativa.codigoLote && <p>Lote {ativa.codigoLote} · validade {ativa.validade?.split('-').reverse().join('/')}</p>}
        <p>{ativa.recebida} de {ativa.quantidade} recebidas</p>
        {ativa.divergencia && <p>Diferença de {ativa.quantidade - ativa.recebida} unidades · {ativa.divergencia}</p>}
        <h3>Recebimentos registrados</h3>
        {parcelas.error && <p role="alert">{parcelas.error.message}</p>}
        <ul>{parcelas.data?.map((p, indice) => <li key={indice}>
          {p.quantidade} un. · {p.usuario} · {new Date(p.recebidoEm).toLocaleString('pt-BR')}
        </li>)}</ul>
        {ativa.podeReceber && !ativa.encerradaEm && <>
          {receber.error && <p role="alert">{receber.error.message}</p>}
          <form className="filters" onSubmit={(e) => {
            e.preventDefault()
            const form = e.currentTarget
            const dados = new FormData(form)
            receber.mutate({ id: ativa.id, quantidade: Number(dados.get('quantidade')),
              codigoLote: ativa.codigoLote ? String(dados.get('codigoLote')).trim() : undefined }, { onSuccess: () => form.reset() })
          }}>
            <label className="field"><span className="field__label">Quantidade conferida</span>
              <input className="field__input" name="quantidade" type="number" min={1} max={ativa.quantidade - ativa.recebida} required />
            </label>
            {ativa.codigoLote && <label className="field">
              <span className="field__label">Confirme o lote recebido</span>
              <input className="field__input" name="codigoLote" autoComplete="off" required maxLength={60} />
            </label>}
            <Button type="submit" loading={receber.isPending}>Confirmar recebimento</Button>
          </form>
          {usuario?.perfil === 'SUPERVISOR' && <form className="filters" onSubmit={(e) => {
            e.preventDefault()
            const motivo = String(new FormData(e.currentTarget).get('motivo')).trim()
            if (motivo) encerrar.mutate({ id: ativa.id, motivo })
          }}>
            <label className="field"><span className="field__label">Motivo da diferença</span>
              <input className="field__input" name="motivo" required maxLength={160} />
            </label>
            <Button variant="secondary" type="submit" loading={encerrar.isPending}>Encerrar com diferença</Button>
            {encerrar.error && <p role="alert">{encerrar.error.message}</p>}
          </form>}
        </>}
      </Modal>}
    </section>
  )
}