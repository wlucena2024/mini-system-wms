import { ArrowLeft, Check, Minus, ScanBarcode } from 'lucide-react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import {
  apontarDivergenciaSaida, decidirDivergenciaSaida,
  concluirColetorSaida, desfazerLeituraSaida, listarDocumentosSaida,
  obterConferenciaSaida, registrarLeituraSaida,
} from '../api/coletorSaida'
import type { ConferenciaSaida, DecisaoSeparacao, EtapaSaida } from '../api/coletorSaida'
import { normalizarEtiqueta } from '../utils/etiqueta'
import { useAuth } from '../auth/AuthContext'
import { ROTAS_COLETORES_SAIDA } from '../auth/permissoesTelas'
import { Button } from '../components/Button'
import { ConfirmDialog } from '../components/ConfirmDialog'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { FieldError } from '../components/FieldError'
import { PageHeader } from '../components/PageHeader'
import { Spinner } from '../components/Spinner'
import { TablePanel } from '../components/TablePanel'
import { invalidarAcompanhamentoSaida, invalidarExpedicoes, useStatusColetoresSaida } from '../hooks/useExpedicoes'
import { useToast } from '../hooks/useToast'

const TEXTO = {
  separacao: {
    titulo: 'Coletor de separação',
    documento: 'Pedido para separar',
    vazio: 'Nenhum pedido aguardando separação',
    descricao: 'Pedidos reservados ou com baixa direta ficam disponíveis para separação.',
    concluir: 'Concluir separação',
    concluida: 'Pedido separado. Crie ou abra a expedição para iniciar a conferência de saída.',
  },
  expedicao: {
    titulo: 'Coletor de expedição',
    documento: 'Expedição pendente',
    vazio: 'Nenhuma expedição pronta para conferir',
    descricao: 'Conclua a separação do pedido e cadastre uma expedição em Saída › Expedição.',
    concluir: 'Confirmar expedição',
    concluida: 'Expedição confirmada. A saída foi concluída.',
  },
} as const

export function ColetorSaidaPage({ etapa }: { etapa: EtapaSaida }) {
  const navigate = useNavigate()
  const status = useStatusColetoresSaida()
  return (
    <section className="page">
      <PageHeader title={TEXTO[etapa].titulo} icon={ScanBarcode}>
        <Button variant="secondary" onClick={() => navigate('/expedicoes')}
            iconLeft={<ArrowLeft size={16} aria-hidden="true" />}>
          Expedições
        </Button>
      </PageHeader>
      {status.isLoading && <Spinner label="Carregando coletor..." />}
      {status.isError && <ErrorState message="Não foi possível carregar o coletor." onRetry={() => status.refetch()} />}
      {status.isSuccess && (status.data.ativo
        ? <FilaSaida key={etapa} etapa={etapa} />
        : <EmptyState title="Coletores de saída desativados"
            message="Ative em Configurações › Setup técnico › Estratégias › Expedição." />)}
    </section>
  )
}

function FilaSaida({ etapa }: { etapa: EtapaSaida }) {
  const navigate = useNavigate()
  const status = useStatusColetoresSaida()
  const [params, setParams] = useSearchParams()
  const [ocupado, setOcupado] = useState(false)
  const fila = useQuery({
    queryKey: ['coletor-saida', etapa, 'fila'],
    queryFn: () => listarDocumentosSaida(etapa),
  })
  if (fila.isLoading) return <Spinner label="Carregando documentos..." />
  if (fila.isError) return <ErrorState message="Não foi possível carregar os documentos." onRetry={() => fila.refetch()} />
  if (!fila.data?.length) return <EmptyState title={TEXTO[etapa].vazio} message={TEXTO[etapa].descricao} />

  const selecionado = fila.data.find((item) => String(item.id) === params.get('documento'))
  return (
    <>
      <section className="panel" aria-label="Documento em conferência">
        <label className="field">
          <span className="field__label">{TEXTO[etapa].documento}</span>
          <select className="field__input" value={selecionado?.id ?? ''} disabled={ocupado}
              onChange={(event) => setParams(event.target.value ? { documento: event.target.value } : {})}>
            <option value="">Selecione o documento</option>
            {fila.data.map((item) => (
              <option key={item.id} value={item.id}>
                {etapa === 'expedicao' && `Expedição #${item.id} · `}
                {item.pedidoNumero}{item.cliente && ` · ${item.cliente}`}
                {item.transportadora && ` · ${item.transportadora}`}
              </option>
            ))}
          </select>
        </label>
      </section>
      {selecionado && (
        <Conferencia key={selecionado.id} etapa={etapa} id={selecionado.id} onOcupado={setOcupado}
            onConcluir={(irCheckout) => {
              if (irCheckout && etapa === 'separacao'
                  && (selecionado.fluxoSaida ? selecionado.fluxoSaida === 'CHECKOUT_VOLUMES' : status.data?.checkoutAtivo)) {
                navigate(ROTAS_COLETORES_SAIDA.checkout + '?documento=' + selecionado.id)
              } else setParams({}, { replace: true })
            }} />
      )}
    </>
  )
}

interface ConferenciaProps {
  etapa: EtapaSaida
  id: number
  onOcupado: (ocupado: boolean) => void
  onConcluir: (irCheckout: boolean) => void
}

function Conferencia({ etapa, id, onOcupado, onConcluir }: ConferenciaProps) {
  const { usuario } = useAuth()
  const [motivo, setMotivo] = useState('')
  const [decisao, setDecisao] = useState<DecisaoSeparacao | null>(null)
  const queryClient = useQueryClient()
  const { showToast } = useToast()
  const [codigo, setCodigo] = useState('')
  const [saldoLote, setSaldoLote] = useState('')
  const [endereco, setEndereco] = useState('')
  const [erro, setErro] = useState<string>()
  const [mensagem, setMensagem] = useState('')
  const [pendente, setPendente] = useState(false)
  const emCurso = useRef(false)
  const input = useRef<HTMLInputElement>(null)
  const chave = ['coletor-saida', etapa, id] as const
  const query = useQuery({ queryKey: chave, queryFn: () => obterConferenciaSaida(etapa, id) })
  const carregado = query.isSuccess
  const checkout = query.data?.checkout

  useEffect(() => {
    if (carregado) input.current?.focus()
  }, [carregado, checkout?.concluidoEm])

  async function operar(acao: () => Promise<ConferenciaSaida | void>, retorno: string, irCheckout = false) {
    if (emCurso.current) return
    emCurso.current = true
    setPendente(true)
    onOcupado(true)
    setErro(undefined)
    setMensagem('')
    try {
      const atualizada = await acao()
      if (atualizada) {
        queryClient.setQueryData(chave, atualizada)
        invalidarAcompanhamentoSaida(queryClient)
        setMensagem(retorno)
      } else {
        onConcluir(irCheckout)
        invalidarExpedicoes(queryClient)
        showToast(retorno, 'success')
      }
    } catch (err) {
      setErro(err instanceof Error ? err.message : 'Não foi possível registrar a operação. Confira o progresso antes de tentar novamente.')
      if (navigator.onLine) void query.refetch()
    } finally {
      emCurso.current = false
      setPendente(false)
      onOcupado(false)
      input.current?.focus()
    }
  }

  function ler(event: FormEvent) {
    event.preventDefault()
    if (emCurso.current) return
    const leitura = normalizarEtiqueta(codigo)
    if (etapa === 'separacao' && /^[EL][0-9]{1,19}$/.test(leitura)) {
      const itensPedido = query.data?.itens ?? []
      const identificador = leitura.slice(1)
      const lotesPedido = itensPedido.flatMap((item) => item.lotes ?? [])
      setCodigo('')
      setErro(undefined)
      setMensagem('')
      input.current?.focus()
      if (leitura.startsWith('E')) {
        const posicao = itensPedido.flatMap((item) => item.enderecos ?? [])
          .find((item) => String(item.enderecoId) === identificador && item.separadas < item.quantidade)
        const loteNaPosicao = lotesPedido.find((item) => String(item.enderecoId) === identificador
          && !item.bloqueado && item.separadas < item.quantidade)
        if (!posicao && !loteNaPosicao) {
          setErro('A posição da etiqueta não tem itens pendentes para este pedido.')
          return
        }
        setEndereco(identificador)
        setSaldoLote('')
        setMensagem(`Posição ${posicao?.codigo ?? loteNaPosicao?.endereco} selecionada.`)
      } else {
        const lote = lotesPedido.find((item) => String(item.saldoId) === identificador
          && !item.bloqueado && item.separadas < item.quantidade)
        if (!lote || (endereco && String(lote.enderecoId) !== endereco)) {
          setErro('A etiqueta de lote não corresponde a um saldo pendente na posição selecionada.')
          return
        }
        setSaldoLote(identificador)
        setEndereco(lote.enderecoId?.toString() ?? '')
        setMensagem(`Lote ${lote.lote} selecionado. Leia o produto para registrar a retirada.`)
      }
      return
    }
    if (!(checkout ? /^V[0-9]{1,19}$/ : /^[0-9]{1,32}$/).test(leitura)) {
      const orientacao = etapa === 'separacao' ? 'Leia um código de produto ou uma etiqueta de posição ou lote.'
        : 'Leia ou digite um código numérico de até 32 dígitos.'
      setErro(checkout ? 'Leia ou digite o código da etiqueta do volume.' : orientacao)
      input.current?.focus()
      return
    }
    setCodigo('')
    const lote = query.data?.itens.flatMap((item) => item.lotes ?? [])
      .find((posicao) => String(posicao.saldoId) === saldoLote)
    const enderecoLido = lote ? lote.enderecoId ?? undefined : endereco ? Number(endereco) : undefined
    void operar(() => registrarLeituraSaida(etapa, id, leitura, enderecoLido, lote?.saldoId), 'Leitura registrada.')
  }

  if (query.isLoading) return <Spinner label="Carregando itens do pedido..." />
  if (query.isError && !query.data) return <ErrorState message={query.error.message} onRetry={() => query.refetch()} />
  if (checkout) {
    const lidos = checkout.volumes.filter((volume) => volume.lidoEm).length
    return (
      <>
        <section className="panel">
          {!checkout.concluidoEm ? (
            <>
              <p>Conclua o checkout do pedido {checkout.pedidoNumero} para liberar a leitura.</p>
              <Link className="btn btn--secondary" to={ROTAS_COLETORES_SAIDA.checkout + '?documento=' + checkout.pedidoId}>
                Abrir checkout
              </Link>
            </>
          ) : (
            <>
              <div className="coletor-progresso">
                <strong>{lidos} de {checkout.volumes.length} volumes conferidos</strong>
                <progress aria-label="Volumes conferidos" value={lidos} max={checkout.volumes.length || 1} />
              </div>
              <form className="filters" onSubmit={ler}>
                <label className="field">
                  <span className="field__label">Código da etiqueta do volume</span>
                  <input ref={input} className="field__input" autoComplete="off" readOnly={pendente}
                    value={codigo} onChange={(evento) => setCodigo(evento.target.value)} />
                </label>
                <Button type="submit" disabled={pendente}>Registrar volume</Button>
              </form>
              <FieldError id="coletor-volume-erro" message={erro} />
              <p role="status">{pendente ? 'Registrando leitura…' : mensagem}</p>
            </>
          )}
        </section>
        <TablePanel title="Volumes do pedido" count={checkout.volumes.length}>
          <table className="table">
            <thead><tr><th>Volume</th><th>Conferência</th><th>Operador</th></tr></thead>
            <tbody>{checkout.volumes.map((volume) => (
              <tr key={volume.id}><td>{volume.codigo}</td><td>{volume.lidoEm ? 'Conferido' : 'Pendente'}</td>
                <td>{volume.lidoPor ?? '—'}</td></tr>
            ))}</tbody>
          </table>
        </TablePanel>
        <div className="coletor-acoes">
          <Button type="button" disabled={pendente || !checkout.concluidoEm || lidos === 0 || lidos !== checkout.volumes.length}
            iconLeft={<Check size={16} />} onClick={() => {
              void operar(() => concluirColetorSaida(etapa, id), TEXTO.expedicao.concluida)
            }}>Confirmar expedição</Button>
        </div>
      </>
    )
  }
  const itens = query.data?.itens ?? []
  const lotes = itens.flatMap((item) => (item.lotes ?? []).map((lote) => ({ ...lote, sku: item.produtoCodigo })))
  const enderecos = [...new Map(itens.flatMap((item) => item.enderecos ?? [])
    .map((posicao) => [posicao.enderecoId, posicao])).values()]
  const previsto = itens.reduce((total, item) => total + item.quantidade, 0)
  const conferido = itens.reduce((total, item) => total + item.quantidadeConferida, 0)
  const completo = itens.length > 0 && itens.every((item) => item.quantidadeConferida === item.quantidade)
  const divergencia = query.data?.divergenciaPendente

  function decidir(acao: DecisaoSeparacao) {
    setDecisao(null)
    void operar(async () => {
      await decidirDivergenciaSaida(id, acao)
      if (acao === 'RETOMAR') return obterConferenciaSaida(etapa, id)
    }, 'Decisão registrada.', acao === 'PARCIAL')
  }

  return (
    <>
      <section className="panel" aria-label="Leitura do pedido">
        <div className="coletor-progresso">
          <strong>{conferido} de {previsto} unidades conferidas</strong>
          <progress aria-label="Progresso da conferência" value={conferido} max={previsto || 1} />
        </div>
        <form className="filters" onSubmit={ler}>
          {lotes.length > 0 && <label className="field">
            <span className="field__label">Lote da retirada</span>
            <select className="field__input" value={saldoLote} onChange={(e) => setSaldoLote(e.target.value)} disabled={pendente}>
              <option value="">Sem lote selecionado</option>
              {lotes.map((lote) => <option key={lote.saldoId} value={lote.saldoId} disabled={lote.bloqueado}>
                {lote.sku} · {lote.lote} · {lote.endereco ?? 'Sem endereço'} · {lote.separadas}/{lote.quantidade}{lote.bloqueado && ' · Bloqueado'}
              </option>)}
            </select>
          </label>}
          {enderecos.length > 0 && !saldoLote && <label className="field">
            <span className="field__label">Endereço da retirada</span>
            <select className="field__input" value={endereco} onChange={(e) => setEndereco(e.target.value)} disabled={pendente}>
              <option value="">Sem endereço</option>
              {enderecos.map((posicao) => <option key={posicao.enderecoId} value={posicao.enderecoId}>{posicao.codigo}</option>)}
            </select>
          </label>}
          <div className="field">
            <label className="field__label" htmlFor="coletor-saida-codigo">
              {etapa === 'separacao' ? 'Ler produto, posição ou lote' : 'Ler código de barras'}
            </label>
            <input ref={input} id="coletor-saida-codigo" className="field__input" inputMode={etapa === 'separacao' ? 'text' : 'numeric'}
                autoComplete="off" value={codigo} readOnly={pendente}
                aria-describedby="coletor-saida-dica coletor-saida-erro" aria-invalid={Boolean(erro)}
                onChange={(event) => setCodigo(event.target.value)} />
          </div>
          <div className="filters__actions">
            <Button variant="primary" type="submit" disabled={pendente || !!divergencia}>Registrar leitura</Button>
          </div>
        </form>
        <p id="coletor-saida-dica" className="field__hint">Use um leitor em modo teclado ou digite o código e pressione Enter.</p>
        <FieldError id="coletor-saida-erro" message={erro} />
        <p className="field__hint" role="status">{pendente ? 'Registrando operação...' : mensagem}</p>
      </section>
      <TablePanel title="Produtos do pedido" count={itens.length}>
        <table className="table">
          <thead><tr>
            <th scope="col">Produto</th>
            <th scope="col">Unidades e códigos de barras</th>
            <th scope="col" className="table__num">Previsto</th>
            <th scope="col" className="table__num">Conferido</th>
            <th scope="col" className="table__actions-col">Ações</th>
          </tr></thead>
          <tbody>
            {itens.map((item) => (
              <tr key={item.produtoId}>
                <td><strong>{item.produtoNome}</strong><br />{item.produtoCodigo}
                  {item.lotes?.map((lote) => <span className="cell-sub" key={lote.saldoId}>
                    Lote {lote.lote} · {lote.validade.split('-').reverse().join('/')} · {lote.endereco ?? 'Sem endereço'} · {lote.separadas}/{lote.quantidade}{lote.bloqueado && ' · Bloqueado'}
                  </span>)}
                  {item.enderecos?.map((posicao) => <span className="cell-sub" key={posicao.enderecoId}>
                    {posicao.codigo} · {posicao.separadas} de {posicao.quantidade} separadas
                  </span>)}
                </td>
                <td>
                  {item.embalagens.length ? item.embalagens.map((embalagem) => (
                    <div key={embalagem.unidadeMedidaId}>
                      <strong>{embalagem.sigla}</strong> {embalagem.ean13}
                      {' · '}{embalagem.quantidadeNaBase} {item.unidadeSigla} por leitura
                    </div>
                  )) : 'Sem código de barras'}
                </td>
                <td className="table__num">{item.quantidade} {item.unidadeSigla}</td>
                <td className="table__num">{item.quantidadeConferida} {item.unidadeSigla}</td>
                <td className="table__actions">
                  {item.quantidadeConferida > 0 && (
                    <button type="button" className="icon-btn" disabled={pendente || !!divergencia}
                        title="Desfazer última leitura" aria-label={'Desfazer leitura de ' + item.produtoNome}
                        onClick={() => { void operar(() => desfazerLeituraSaida(etapa, id, item.produtoId), 'Última leitura desfeita.') }}>
                      <Minus size={16} aria-hidden="true" />
                    </button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </TablePanel>
      <div className="coletor-acoes">
        {itens.some((item) => !item.embalagens.length) && (
          <p className="field__hint">Cadastre os códigos de barras dos produtos para concluir a conferência.</p>
        )}
        <Button variant="primary" disabled={pendente || !completo || !!divergencia} iconLeft={<Check size={16} aria-hidden="true" />}
            onClick={() => { void operar(() => concluirColetorSaida(etapa, id), TEXTO[etapa].concluida, etapa === 'separacao') }}>
          {TEXTO[etapa].concluir}
        </Button>
      </div>
      {etapa === 'separacao' && (
        <section className="panel" aria-label="Divergência de separação">
          {divergencia ? (
            <>
              <p role="status">Aguardando decisão do supervisor. {divergencia}</p>
              {usuario?.perfil === 'SUPERVISOR' && (
                <div className="filters__actions">
                  <Button type="button" variant="secondary" disabled={pendente}
                    onClick={() => decidir('RETOMAR')}>Retomar separação</Button>
                  <Button type="button" disabled={pendente || conferido === 0 || completo}
                    onClick={() => setDecisao('PARCIAL')}>Aprovar saída parcial</Button>
                  <Button type="button" variant="secondary" disabled={pendente}
                    onClick={() => setDecisao('CANCELAR')}>Cancelar pedido</Button>
                </div>
              )}
            </>
          ) : (
            <form className="form" onSubmit={(evento) => {
              evento.preventDefault()
              void operar(() => apontarDivergenciaSaida(id, motivo.trim()), 'Divergência registrada.')
            }}>
              <label className="field">
                <span className="field__label">Motivo da divergência</span>
                <input className="field__input" required maxLength={160} value={motivo}
                  onChange={(evento) => setMotivo(evento.target.value)} />
              </label>
              <Button type="submit" variant="secondary" disabled={pendente || !motivo.trim()}>
                Enviar ao supervisor
              </Button>
            </form>
          )}
          <ConfirmDialog open={decisao !== null} title="Decidir divergência"
            message={decisao === 'CANCELAR' ? 'O pedido será cancelado e o saldo será recomposto.'
              : 'O pedido seguirá com a quantidade conferida e o saldo da diferença será recomposto.'}
            onCancel={() => setDecisao(null)} onConfirm={() => { if (decisao) decidir(decisao) }} />
        </section>
      )}
    </>
  )
}
