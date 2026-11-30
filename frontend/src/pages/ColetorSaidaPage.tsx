import { ArrowLeft, Check, Minus, ScanBarcode } from 'lucide-react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import {
  apontarDivergenciaSaida, decidirDivergenciaSaida,
  concluirColetorSaida, desfazerLeituraSaida, listarDocumentosSaida,
  obterConferenciaSaida, registrarLeituraSaida,
} from '../api/coletorSaida'
import type { ConferenciaSaida, DecisaoSeparacao, EtapaSaida } from '../api/coletorSaida'
import { ApiError } from '../api/client'
import { useAuth } from '../auth/AuthContext'
import { Button } from '../components/Button'
import { ConfirmDialog } from '../components/ConfirmDialog'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { FieldError } from '../components/FieldError'
import { PageHeader } from '../components/PageHeader'
import { Spinner } from '../components/Spinner'
import { TablePanel } from '../components/TablePanel'
import { invalidarExpedicoes, useStatusColetoresSaida } from '../hooks/useExpedicoes'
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
            onConcluir={() => setParams({}, { replace: true })} />
      )}
    </>
  )
}

interface ConferenciaProps {
  etapa: EtapaSaida
  id: number
  onOcupado: (ocupado: boolean) => void
  onConcluir: () => void
}

function Conferencia({ etapa, id, onOcupado, onConcluir }: ConferenciaProps) {
  const { usuario } = useAuth()
  const [motivo, setMotivo] = useState('')
  const [decisao, setDecisao] = useState<DecisaoSeparacao | null>(null)
  const queryClient = useQueryClient()
  const { showToast } = useToast()
  const [codigo, setCodigo] = useState('')
  const [erro, setErro] = useState<string>()
  const [mensagem, setMensagem] = useState('')
  const [pendente, setPendente] = useState(false)
  const emCurso = useRef(false)
  const input = useRef<HTMLInputElement>(null)
  const chave = ['coletor-saida', etapa, id] as const
  const query = useQuery({ queryKey: chave, queryFn: () => obterConferenciaSaida(etapa, id) })
  const carregado = query.isSuccess

  useEffect(() => {
    if (carregado) input.current?.focus()
  }, [carregado])

  async function operar(acao: () => Promise<ConferenciaSaida | void>, retorno: string) {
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
        setMensagem(retorno)
      } else {
        onConcluir()
        invalidarExpedicoes(queryClient)
        showToast(retorno, 'success')
      }
    } catch (err) {
      setErro(err instanceof ApiError ? err.message : 'Não foi possível registrar a operação. Confira o progresso antes de tentar novamente.')
      await query.refetch()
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
    const leitura = codigo.trim()
    if (!/^[0-9]{1,32}$/.test(leitura)) {
      setErro('Leia ou digite um código numérico de até 32 dígitos.')
      input.current?.focus()
      return
    }
    setCodigo('')
    void operar(() => registrarLeituraSaida(etapa, id, leitura), 'Leitura registrada.')
  }

  if (query.isLoading) return <Spinner label="Carregando itens do pedido..." />
  if (query.isError && !query.data) return <ErrorState message={query.error.message} onRetry={() => query.refetch()} />
  const itens = query.data?.itens ?? []
  const previsto = itens.reduce((total, item) => total + item.quantidade, 0)
  const conferido = itens.reduce((total, item) => total + item.quantidadeConferida, 0)
  const completo = itens.length > 0 && itens.every((item) => item.quantidadeConferida === item.quantidade)
  const divergencia = query.data?.divergenciaPendente

  function decidir(acao: DecisaoSeparacao) {
    setDecisao(null)
    void operar(async () => {
      await decidirDivergenciaSaida(id, acao)
      if (acao === 'RETOMAR') return obterConferenciaSaida(etapa, id)
    }, 'Decisão registrada.')
  }

  return (
    <>
      <section className="panel" aria-label="Leitura do pedido">
        <div className="coletor-progresso">
          <strong>{conferido} de {previsto} unidades conferidas</strong>
          <progress aria-label="Progresso da conferência" value={conferido} max={previsto || 1} />
        </div>
        <form className="filters" onSubmit={ler}>
          <div className="field">
            <label className="field__label" htmlFor="coletor-saida-codigo">Ler código de barras</label>
            <input ref={input} id="coletor-saida-codigo" className="field__input" inputMode="numeric"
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
                <td><strong>{item.produtoNome}</strong><br />{item.produtoCodigo}</td>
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
            onClick={() => { void operar(() => concluirColetorSaida(etapa, id), TEXTO[etapa].concluida) }}>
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
