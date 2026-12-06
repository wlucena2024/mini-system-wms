import { useState } from 'react'
import type { FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { MapPin } from 'lucide-react'
import { get, post } from '../api/client'
import { Button } from '../components/Button'
import { EtiquetaImprimivel } from '../components/EtiquetaVolume'
import { ErrorState } from '../components/ErrorState'
import { PageHeader } from '../components/PageHeader'
import { TablePanel } from '../components/TablePanel'
import { useSaldosEstoque } from '../hooks/useConsultasOperacionais'

interface Endereco { id: number; codigo: string }
interface Saldo { enderecoId: number | null; codigo: string; quantidade: number; reservado: number }
interface Movimento { id: number; origem: string | null; destino: string | null; quantidade: number; motivo: string; ocorridoEm: string }

const BASE = '/enderecos'

export function EnderecamentoPage() {
  const cache = useQueryClient()
  const [codigo, setCodigo] = useState('')
  const [etiqueta, setEtiqueta] = useState<Endereco | null>(null)
  const [produto, setProduto] = useState('')
  const [origem, setOrigem] = useState('')
  const [destino, setDestino] = useState('')
  const [quantidade, setQuantidade] = useState('')
  const [motivo, setMotivo] = useState('')
  const enderecos = useQuery({ queryKey: ['enderecos', 'cadastro'], queryFn: () => get<Endereco[]>(BASE) })
  const produtos = useSaldosEstoque()
  const saldos = useQuery({ queryKey: ['enderecos', 'saldos', produto], enabled: Boolean(produto),
    queryFn: () => get<Saldo[]>(BASE + '/produtos/' + produto) })
  const historico = useQuery({ queryKey: ['enderecos', 'historico', produto], enabled: Boolean(produto),
    queryFn: () => get<Movimento[]>(BASE + '/produtos/' + produto + '/historico') })

  const cadastrar = useMutation({
    mutationFn: (valor: string) => post<Endereco>(BASE, { codigo: valor }),
    onSuccess: async () => {
      setCodigo('')
      await cache.invalidateQueries({ queryKey: ['enderecos'] })
    },
  })
  const mover = useMutation({
    mutationFn: (registro: { produtoId: number; origemId: number | null; destinoId: number | null; quantidade: number; motivo: string }) =>
      post<void>(BASE + '/movimentar', registro),
    onSuccess: async () => {
      setQuantidade('')
      setMotivo('')
      await cache.invalidateQueries({ queryKey: ['enderecos'] })
    },
  })

  function movimentar(evento: FormEvent) {
    evento.preventDefault()
    mover.mutate({ produtoId: Number(produto), origemId: origem ? Number(origem) : null,
      destinoId: destino ? Number(destino) : null, quantidade: Number(quantidade), motivo: motivo.trim() })
  }

  return (
    <section className="page">
      <PageHeader title="Endereçamento" icon={MapPin}
        description="Cadastre posições e distribua o estoque disponível no armazém." highlight />
      <form className="panel filters" onSubmit={(evento) => { evento.preventDefault(); cadastrar.mutate(codigo.trim()) }}>
        <label className="field">
          <span className="field__label">Novo endereço</span>
          <input className="field__input" value={codigo} onChange={(e) => setCodigo(e.target.value)}
            placeholder="A-01-02" required maxLength={40} />
        </label>
        <Button type="submit" loading={cadastrar.isPending}>Cadastrar endereço</Button>
        {cadastrar.isError && <p role="alert" className="field-error">{cadastrar.error.message}</p>}
      </form>
      {Boolean(enderecos.data?.length) && <section className="panel">
        <h2 className="panel__title">Etiquetas de posição</h2>
        <label className="field">
          <span className="field__label">Escolha o endereço para imprimir</span>
          <select className="field__input" value={etiqueta?.id ?? ''} onChange={(evento) => {
            setEtiqueta(enderecos.data?.find((item) => item.id === Number(evento.target.value)) ?? null)
          }}>
            <option value="">Selecione um endereço</option>
            {enderecos.data?.map((e) => <option key={e.id} value={e.id}>{e.codigo}</option>)}
          </select>
        </label>
      </section>}
      {etiqueta && <EtiquetaImprimivel titulo="Etiqueta de posição" descricao={etiqueta.codigo}
        codigo={'E' + etiqueta.id} onClose={() => setEtiqueta(null)} />}
      <section className="panel">
        <h2 className="panel__title">Consultar e movimentar</h2>
        <p className="field__hint">Entradas e saldos legados ficam em Sem endereço até a armazenagem.</p>
        <label className="field">
          <span className="field__label">Produto</span>
          <select className="field__input" value={produto} onChange={(e) => {
            setProduto(e.target.value); setOrigem(''); setDestino(''); mover.reset()
          }}>
            <option value="">Selecione um produto</option>
            {produtos.data?.map((p) => <option key={p.id} value={p.id}>{p.codigo} · {p.nome}</option>)}
          </select>
        </label>
        {(enderecos.isError || produtos.isError) && <ErrorState message="Não foi possível carregar produtos ou posições."
          onRetry={() => { void enderecos.refetch(); void produtos.refetch() }} />}
        {produto && <form className="filters" onSubmit={movimentar}>
          <label className="field">
            <span className="field__label">Origem</span>
            <select className="field__input" value={origem} onChange={(e) => setOrigem(e.target.value)}>
              <option value="">Sem endereço</option>
              {saldos.data?.filter((s) => s.enderecoId !== null && s.quantidade > s.reservado)
                .map((s) => <option key={s.enderecoId} value={s.enderecoId!}>{s.codigo} · {s.quantidade - s.reservado} livres</option>)}
            </select>
          </label>
          <label className="field">
            <span className="field__label">Destino</span>
            <select className="field__input" value={destino} onChange={(e) => setDestino(e.target.value)}>
              <option value="">Sem endereço</option>
              {enderecos.data?.map((e) => <option key={e.id} value={e.id}>{e.codigo}</option>)}
            </select>
          </label>
          <label className="field">
            <span className="field__label">Quantidade</span>
            <input className="field__input" type="number" value={quantidade}
              onChange={(e) => setQuantidade(e.target.value)} min={1} max={2147483647} required />
          </label>
          <label className="field">
            <span className="field__label">Motivo</span>
            <input className="field__input" value={motivo} onChange={(e) => setMotivo(e.target.value)} required maxLength={160} />
          </label>
          <Button type="submit" disabled={origem === destino || !motivo.trim()} loading={mover.isPending}>Movimentar</Button>
        </form>}
        {mover.isError && <p role="alert" className="field-error">{mover.error.message}</p>}
      </section>
      {produto && <TablePanel title="Saldos por posição" count={saldos.data?.length ?? 0}>
        {saldos.isError && <ErrorState message="Não foi possível carregar os saldos." onRetry={() => saldos.refetch()} />}
        <table className="table">
          <thead><tr><th>Posição</th><th>Físico</th><th>Reservado</th><th>Disponível</th></tr></thead>
          <tbody>{saldos.data?.map((s) => <tr key={s.enderecoId ?? 'sem-endereco'}>
            <td>{s.codigo}</td><td>{s.quantidade}</td><td>{s.reservado}</td><td>{s.quantidade - s.reservado}</td>
          </tr>)}</tbody>
        </table>
      </TablePanel>}
      {produto && <TablePanel title="Últimas movimentações por posição" count={historico.data?.length ?? 0}>
        {historico.isError && <ErrorState message="Não foi possível carregar o histórico." onRetry={() => historico.refetch()} />}
        <table className="table">
          <thead><tr><th>Origem</th><th>Destino</th><th>Quantidade</th><th>Motivo</th><th>Data</th></tr></thead>
          <tbody>{historico.data?.map((m) => <tr key={m.id}>
            <td>{m.origem ?? 'Sem endereço'}</td><td>{m.destino ?? '—'}</td><td>{m.quantidade}</td>
            <td>{m.motivo}</td><td>{new Date(m.ocorridoEm).toLocaleString('pt-BR')}</td>
          </tr>)}</tbody>
        </table>
      </TablePanel>}
    </section>
  )
}
