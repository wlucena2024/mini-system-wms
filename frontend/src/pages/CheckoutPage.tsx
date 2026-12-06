import { PackagePlus, Printer, ScanBarcode, Trash2 } from 'lucide-react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import {
  concluirCheckout, criarVolume, excluirVolume, lerProduto, listarCheckouts, obterCheckout,
  reabrirCheckout, retirarProduto,
} from '../api/checkout'
import type { Checkout, ModoLeituraCheckout } from '../api/checkout'
import { ROTAS_COLETORES_SAIDA } from '../auth/permissoesTelas'
import { Button } from '../components/Button'
import { ConfirmDialog } from '../components/ConfirmDialog'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { EtiquetaVolume } from '../components/EtiquetaVolume'
import { PageHeader } from '../components/PageHeader'
import { Spinner } from '../components/Spinner'
import { TablePanel } from '../components/TablePanel'
import { invalidarAcompanhamentoSaida, useStatusColetoresSaida } from '../hooks/useExpedicoes'

export function CheckoutPage() {
  const [params, setParams] = useSearchParams()
  const status = useStatusColetoresSaida()
  const fila = useQuery({
    queryKey: ['checkout', 'fila'],
    queryFn: listarCheckouts,
    enabled: status.data?.checkoutDisponivel === true,
  })
  const selecionado = fila.data?.find((pedido) => String(pedido.id) === params.get('documento'))
  return (
    <section className="page">
      <PageHeader title="Checkout de volumes" icon={PackagePlus} />
      {(status.isLoading || fila.isLoading) && <Spinner label="Carregando pedidos..." />}
      {status.isError && <ErrorState message={status.error.message} onRetry={() => status.refetch()} />}
      {fila.isError && <ErrorState message={fila.error.message} onRetry={() => fila.refetch()} />}
      {status.isSuccess && !status.data.checkoutDisponivel && (
        <EmptyState title="Checkout desativado" message="Ative o checkout em Estratégias › Expedição." />
      )}
      {fila.isSuccess && !fila.data.length && (
        <EmptyState title="Nenhum pedido para checkout" message="Conclua a separação para embalar o pedido." />
      )}
      {!!fila.data?.length && (
        <section className="panel">
          <label className="field">
            <span className="field__label">Pedido separado</span>
            <select className="field__input" value={selecionado?.id ?? ''}
              onChange={(evento) => setParams(evento.target.value ? { documento: evento.target.value } : {})}>
              <option value="">Selecione o pedido</option>
              {fila.data.map((pedido) => <option key={pedido.id} value={pedido.id}>
                {pedido.pedidoNumero}{pedido.cliente && ' · ' + pedido.cliente}
              </option>)}
            </select>
          </label>
        </section>
      )}
      {selecionado && <EmbalarPedido key={selecionado.id} pedidoId={selecionado.id} />}
    </section>
  )
}

function EmbalarPedido({ pedidoId }: { pedidoId: number }) {
  const cache = useQueryClient()
  const [volumeId, selecionar] = useState<number>()
  const [codigo, setCodigo] = useState('')
  const [embalagens, setEmbalagens] = useState('1')
  const [modo, setModo] = useState<ModoLeituraCheckout>('AUTOMATICO')
  const [novasEtiquetas, setNovasEtiquetas] = useState<string[]>([])
  const [etiqueta, setEtiqueta] = useState<string>()
  const [excluir, setExcluir] = useState(false)
  const [reabrir, setReabrir] = useState(false)
  const input = useRef<HTMLInputElement>(null)
  const chave = ['checkout', pedidoId] as const
  const query = useQuery({ queryKey: chave, queryFn: () => obterCheckout(pedidoId) })
  const operacao = useMutation({
    networkMode: 'always',
    mutationFn: (acao: () => Promise<Checkout>) => acao(),
    onSuccess: (dados) => {
      cache.setQueryData(chave, dados)
      void cache.invalidateQueries({ queryKey: ['coletor-saida'] })
      void cache.invalidateQueries({ queryKey: ['expedicoes'] })
      void cache.invalidateQueries({ queryKey: ['pedidos'] })
      invalidarAcompanhamentoSaida(cache)
    },
    onError: () => void query.refetch(),
  })
  const dados = query.data
  const volume = dados?.volumes.find((item) => item.id === volumeId) ?? dados?.volumes[dados.volumes.length - 1]
  const completo = !!dados?.volumes.length && dados.volumes.every((item) => item.itens.length > 0)
    && dados.produtos.every((item) => item.embalado === item.previsto)
  const bloqueado = operacao.isPending || !!dados?.concluidoEm

  useEffect(() => {
    if (!bloqueado) input.current?.focus()
  }, [volume?.id, bloqueado])

  function ler(evento: FormEvent) {
    evento.preventDefault()
    if (!dados || bloqueado) return
    operacao.mutate(() => lerProduto(pedidoId, volume?.id, codigo.trim(), Number(embalagens), modo), {
      onSuccess: (atual) => {
        const novos = atual.volumes.filter((v) => !dados.volumes.some((anterior) => anterior.id === v.id))
        setNovasEtiquetas(novos.filter((v) => v.caixaFechada).map((v) => v.codigo))
        selecionar(volume && !volume.caixaFechada ? volume.id
          : atual.volumes.find((v) => !v.caixaFechada)?.id ?? novos[0]?.id)
        setCodigo('')
        setEmbalagens('1')
        input.current?.focus()
      },
    })
  }

  if (query.isLoading) return <Spinner label="Carregando volumes..." />
  if (!dados) return <ErrorState message={query.error?.message ?? 'Não foi possível consultar o checkout.'} onRetry={() => query.refetch()} />

  return (
    <>
      <section className="panel">
        <div className="filters__actions">
          <Button type="button" disabled={bloqueado} iconLeft={<PackagePlus size={16} />}
            onClick={() => operacao.mutate(() => criarVolume(pedidoId), {
              onSuccess: (atual) => selecionar(atual.volumes[atual.volumes.length - 1]?.id),
            })}>Novo volume para unidades soltas</Button>
          {dados.concluidoEm
            ? <Button type="button" variant="secondary" disabled={operacao.isPending}
                onClick={() => setReabrir(true)}>Reabrir checkout</Button>
            : <Button type="button" variant="secondary" disabled={!completo || bloqueado}
                onClick={() => operacao.mutate(() => concluirCheckout(pedidoId))}>Concluir checkout</Button>}
          {dados.expedicaoId && (
            <Link className="btn btn--secondary" to={ROTAS_COLETORES_SAIDA.expedicao + '?documento=' + dados.expedicaoId}>
              Abrir expedição
            </Link>
          )}
        </div>
        <p role="status">{dados.concluidoEm
          ? 'Checkout concluído. Leia as etiquetas na expedição.'
          : 'Leia o GTIN da caixa fechada para gerar uma etiqueta. Unidades soltas ficam no volume selecionado.'}</p>
        {operacao.error && <p role="alert" className="state--error">{operacao.error.message}</p>}
      </section>
      <TablePanel title="Quantidades do pedido" count={dados.produtos.length}>
        <table className="table">
          <thead><tr><th>Produto</th><th>Previsto</th><th>Embalado</th><th>Falta embalar</th></tr></thead>
          <tbody>{dados.produtos.map((item) => <tr key={item.id}>
            <td>{item.codigo} · {item.nome}</td>
            <td>{item.previsto} {item.unidade}</td>
            <td>{item.embalado} {item.unidade}</td>
            <td>{item.previsto - item.embalado} {item.unidade}</td>
          </tr>)}</tbody>
        </table>
      </TablePanel>
      {(!dados.concluidoEm || volume) && (
        <section className="panel">
          {volume && (
          <label className="field">
            <span className="field__label">Volume em edição</span>
            <select className="field__input" disabled={operacao.isPending} value={volume.id}
              onChange={(evento) => selecionar(Number(evento.target.value))}>
              {dados.volumes.map((item, indice) => <option key={item.id} value={item.id}>
                Volume {indice + 1} · {item.codigo} · {item.caixaFechada ? 'Caixa fechada' : 'Unidades soltas'}
              </option>)}
            </select>
          </label>
          )}
          {!dados.concluidoEm && (
            <form className="filters" onSubmit={ler}>
              <label className="field">
                <span className="field__label">Modo de leitura</span>
                <select className="field__input" value={modo} disabled={bloqueado}
                  onChange={(evento) => setModo(evento.target.value as ModoLeituraCheckout)}>
                  <option value="AUTOMATICO">Automático pelo GTIN</option>
                  <option value="CAIXA_FECHADA">Gerar etiqueta de caixa fechada</option>
                  <option value="TRANSFERIR" disabled={!volume || volume.caixaFechada}>Transferir caixa do volume atual</option>
                </select>
              </label>
              <label className="field">
                <span className="field__label">Código do produto ou da embalagem</span>
                <input ref={input} className="field__input" inputMode="numeric" required pattern="[0-9]{1,32}"
                  value={codigo} readOnly={bloqueado} onChange={(evento) => setCodigo(evento.target.value)} />
              </label>
              <label className="field">
                <span className="field__label">Embalagens desta leitura</span>
                <input className="field__input" type="number" min={1} max={2147483647} required value={embalagens}
                  disabled={bloqueado} onChange={(evento) => setEmbalagens(evento.target.value)} />
              </label>
              <Button type="submit" disabled={bloqueado || (modo === 'TRANSFERIR' && (!volume || volume.caixaFechada))}
                iconLeft={<ScanBarcode size={16} />}>Registrar leitura</Button>
            </form>
          )}
          <div className="filters__actions">
            {dados.volumes.filter((v) => novasEtiquetas.includes(v.codigo)).map((v) => (
              <Button key={v.id} type="button" variant="secondary" iconLeft={<Printer size={16} />}
                onClick={() => setEtiqueta(v.codigo)}>Imprimir nova etiqueta {v.codigo}</Button>
            ))}
          </div>
          {volume && (<>
          {volume.itens.length ? (
            <ul>{volume.itens.map((item) => {
              const produto = dados.produtos.find((p) => p.id === item.produtoId)
              return <li key={item.produtoId}>
                {produto?.nome ?? item.produtoId} · {item.quantidade} {produto?.unidade}{' '}
                {!dados.concluidoEm && !volume.caixaFechada && <button type="button" className="icon-btn" disabled={bloqueado}
                  aria-label={'Retirar ' + produto?.nome} title="Retirar produto"
                  onClick={() => operacao.mutate(() => retirarProduto(pedidoId, volume.id, item.produtoId))}>
                  <Trash2 size={15} aria-hidden="true" />
                </button>}
              </li>
            })}</ul>
          ) : <p>Volume vazio</p>}
          <div className="filters__actions">
            <Button type="button" variant="secondary" disabled={!volume.itens.length}
              iconLeft={<Printer size={16} />} onClick={() => setEtiqueta(volume.codigo)}>Etiqueta {volume.codigo}</Button>
            {!dados.concluidoEm && <Button type="button" variant="secondary" disabled={bloqueado}
              onClick={() => setExcluir(true)}>Excluir volume</Button>}
          </div>
          <ConfirmDialog open={excluir} title="Excluir este volume?"
            message="Os itens desse volume voltarão a ficar disponíveis para embalar."
            onCancel={() => setExcluir(false)} onConfirm={() => {
              setExcluir(false)
              operacao.mutate(() => excluirVolume(pedidoId, volume.id))
            }} />
          </>)}
        </section>
      )}
      <ConfirmDialog open={reabrir} title="Reabrir checkout?"
        message="As leituras já feitas na expedição serão limpas."
        onCancel={() => setReabrir(false)} onConfirm={() => {
          setReabrir(false)
          operacao.mutate(() => reabrirCheckout(pedidoId))
        }} />
      {etiqueta && <EtiquetaVolume pedido={dados.pedidoNumero} codigo={etiqueta} onClose={() => setEtiqueta(undefined)} />}
    </>
  )
}
