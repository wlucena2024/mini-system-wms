import { ArrowLeft, Check, Minus, ScanBarcode } from 'lucide-react'
import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { ApiError } from '../api/client'
import { conferirItem, concluirColetor, desfazerLeitura } from '../api/recebimentos'
import type { RecebimentoResponse } from '../api/types'
import { Button } from '../components/Button'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { FieldError } from '../components/FieldError'
import { PageHeader } from '../components/PageHeader'
import { Spinner } from '../components/Spinner'
import { TablePanel } from '../components/TablePanel'
import { invalidarRecebimentos, useRecebimentos, useStatusColetor } from '../hooks/useRecebimentos'
import { useToast } from '../hooks/useToast'

function agruparProdutos(nota: RecebimentoResponse) {
  const produtos = new Map<string, RecebimentoResponse['itens'][number]>()
  for (const item of nota.itens) {
    const chave = JSON.stringify([item.produtoId, item.codigoLote ?? null])
    const produto = produtos.get(chave)
    if (produto) {
      produto.quantidade += item.quantidade
      produto.quantidadeConferida += item.quantidadeConferida
    } else {
      produtos.set(chave, { ...item })
    }
  }
  return [...produtos.values()]
}

export function ColetorRecebimentoPage() {
  const navigate = useNavigate()
  const status = useStatusColetor()
  return (
    <section className="page">
      <PageHeader title="Coletor virtual de recebimento" icon={ScanBarcode}>
        <Button variant="secondary" onClick={() => navigate('/recebimentos')}
            iconLeft={<ArrowLeft size={16} aria-hidden="true" />}>
          Recebimentos
        </Button>
      </PageHeader>
      {status.isLoading && <Spinner label="Carregando o coletor..." />}
      {status.isError && <ErrorState message="Não foi possível carregar o coletor." onRetry={() => status.refetch()} />}
      {status.isSuccess && (status.data.ativo
        ? <Coletor />
        : <EmptyState title="Coletor desativado" message="Ative o coletor de recebimento em Configurações › Setup técnico › Estratégias." />)}
    </section>
  )
}

function Coletor() {
  const query = useRecebimentos()
  const queryClient = useQueryClient()
  const { showToast } = useToast()
  const [params, setParams] = useSearchParams()
  const [lote, setLote] = useState('')
  const [ean13, setEan13] = useState('')
  const [erro, setErro] = useState<string>()
  const [pendente, setPendente] = useState(false)
  const [leitura, setLeitura] = useState('')
  const ocupado = useRef(false)
  const input = useRef<HTMLInputElement>(null)
  const notas = (query.data ?? []).filter((item) => item.status === 'RASCUNHO'
    && item.notaFiscal && item.conferenciaObrigatoria !== false)
  const nota = notas.find((item) => String(item.id) === params.get('nota'))
  const notaId = nota?.id
  const produtos = nota ? agruparProdutos(nota) : []
  const previsto = produtos.reduce((total, item) => total + item.quantidade, 0)
  const conferido = produtos.reduce((total, item) => total + item.quantidadeConferida, 0)

  useEffect(() => {
    if (notaId) input.current?.focus()
  }, [notaId])

  async function operar(acao: () => Promise<RecebimentoResponse>, mensagem: string) {
    if (ocupado.current) return
    ocupado.current = true
    setPendente(true)
    setErro(undefined)
    setLeitura('')
    try {
      const atualizada = await acao()
      queryClient.setQueryData<RecebimentoResponse[]>(['recebimentos'], (anteriores) =>
        anteriores?.map((item) => item.id === atualizada.id ? atualizada : item))
      if (atualizada.status === 'CONFIRMADO') {
        invalidarRecebimentos(queryClient)
        setParams({})
        showToast('Nota conferida e recebimento confirmado. Estoque atualizado.', 'success')
      } else {
        setLeitura(mensagem)
      }
    } catch (err) {
      setErro(err instanceof ApiError ? err.message : 'Não foi possível registrar a operação. Atualize a nota e tente novamente.')
      await query.refetch()
    } finally {
      ocupado.current = false
      setPendente(false)
      input.current?.focus()
    }
  }

  function registrar(event: FormEvent) {
    event.preventDefault()
    if (!nota || ocupado.current) return
    const codigo = ean13.trim()
    if (!/^[0-9]{1,32}$/.test(codigo)) {
      setErro('Leia ou digite um código de barras numérico de até 32 dígitos.')
      input.current?.focus()
      return
    }
    setEan13('')
    void operar(() => conferirItem(nota.id, codigo, 1, lote || undefined), 'Leitura registrada.')
  }

  if (query.isLoading) return <Spinner label="Carregando notas fiscais..." />
  if (query.isError) return <ErrorState message="Não foi possível carregar as notas fiscais." onRetry={() => query.refetch()} />
  if (!notas.length) return (
    <EmptyState title="Nenhuma nota fiscal para conferir"
        message="Cadastre ou edite um recebimento em rascunho e informe a nota fiscal para iniciar a conferência." />
  )

  return (
    <>
      <section className="panel" aria-label="Conferência da nota">
        <div className="form">
          <label className="field">
            <span className="field__label">Nota fiscal em rascunho</span>
            <select className="field__input" value={nota?.id ?? ''} disabled={pendente}
                onChange={(event) => {
                  const selecionada = event.target.value
                  setParams(selecionada ? { nota: selecionada } : {})
                  setErro(undefined)
                  setEan13('')
                  setLote('')
                  setLeitura('')
                }}>
              <option value="">Selecione a nota fiscal</option>
              {notas.map((item) => <option key={item.id} value={item.id}>{item.notaFiscal} · {item.fornecedor}</option>)}
            </select>
          </label>
        </div>
        {nota && (
          <>
            <div className="coletor-progresso">
              <strong>{conferido} de {previsto} unidades conferidas</strong>
              <progress aria-label="Progresso da conferência" value={conferido} max={previsto || 1} />
            </div>
            <form className="filters" onSubmit={registrar}>
              {nota.itens.some((item) => item.codigoLote) && <label className="field">
                <span className="field__label">Lote da leitura</span>
                <select className="field__input" value={lote} onChange={(e) => setLote(e.target.value)} disabled={pendente}>
                  <option value="">Sem lote selecionado</option>
                  {[...new Set(nota.itens.flatMap((item) => item.codigoLote ? [item.codigoLote] : []))]
                    .map((codigo) => <option key={codigo} value={codigo}>{codigo}</option>)}
                </select>
              </label>}
              <div className="field">
                <label className="field__label" htmlFor="coletor-ean">Ler código de barras</label>
                <input ref={input} id="coletor-ean" className="field__input" inputMode="numeric" autoComplete="off"
                    aria-describedby="coletor-instrucao coletor-erro" aria-invalid={Boolean(erro)} readOnly={pendente}
                    value={ean13} onChange={(event) => setEan13(event.target.value)} />
              </div>
              <div className="filters__actions">
                <Button variant="primary" type="submit" disabled={pendente}>Registrar leitura</Button>
              </div>
            </form>
            <p id="coletor-instrucao" className="field__hint">Use um leitor em modo teclado ou digite o código e pressione Enter.</p>
            <FieldError id="coletor-erro" message={erro} />
            <p className="field__hint" role="status">{pendente ? 'Registrando operação...' : leitura}</p>
          </>
        )}
      </section>
      {nota && (
        <>
          <TablePanel title="Produtos da nota fiscal" count={produtos.length}>
            <table className="table">
              <thead><tr>
                <th scope="col">Produto</th><th scope="col">Unidades e códigos de barras</th>
                <th scope="col" className="table__num">Previsto</th>
                <th scope="col" className="table__num">Conferido</th>
                <th scope="col" className="table__actions-col">Ações</th>
              </tr></thead>
              <tbody>
                {produtos.map((item) => (
                  <tr key={JSON.stringify([item.produtoId, item.codigoLote ?? null])}>
                    <td><strong>{item.produtoNome}</strong><br />{item.produtoCodigo}
                      {item.codigoLote && <span className="cell-sub">Lote {item.codigoLote} · validade {item.validade?.split('-').reverse().join('/')}</span>}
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
                        <button type="button" className="icon-btn" disabled={pendente || !item.quantidadeConferida}
                            title="Desfazer uma leitura" aria-label={'Desfazer leitura de ' + item.produtoNome}
                            onClick={() => { void operar(() => desfazerLeitura(nota.id, item.produtoId, item.codigoLote ?? undefined), 'Última leitura desfeita.') }}>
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
            {produtos.some((item) => !item.embalagens.length) && (
              <p className="field__hint">Cadastre os códigos de barras dos produtos antes de concluir no coletor.</p>
            )}
            <Button variant="primary" disabled={pendente || previsto === 0 || conferido !== previsto}
                iconLeft={<Check size={16} aria-hidden="true" />}
                onClick={() => { void operar(() => concluirColetor(nota.id), '') }}>
              Confirmar recebimento
            </Button>
          </div>
        </>
      )}
    </>
  )
}
