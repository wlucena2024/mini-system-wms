import { TablePanel } from '../components/TablePanel'
import { PaginacaoLista } from '../components/PaginacaoLista'
import { PageHeader } from '../components/PageHeader'
import { Package, Pencil, Plus, RotateCcw, Trash2 } from 'lucide-react'
import { useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { ApiError } from '../api/client'
import { useAuth } from '../auth/AuthContext'
import type { CadastroProdutoRequest, ProdutoResponse, Violation } from '../api/types'
import { Button } from '../components/Button'
import { CargaInicialDialog } from '../components/CargaInicialDialog'
import { ConfirmDialog } from '../components/ConfirmDialog'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { FieldError } from '../components/FieldError'
import { Modal } from '../components/Modal'
import { codigoDaEmbalagem, preencherGtin14Pendentes, ProdutoEmbalagensFields } from '../components/ProdutoEmbalagensFields'
import type { EmbalagemForm, UnidadeEmbalagem } from '../components/ProdutoEmbalagensFields'
import { Spinner } from '../components/Spinner'
import { StatusBadge } from '../components/StatusBadge'
import {
  useAtualizarProduto,
  useCriarProduto,
  useExcluirProduto,
  useReativarProduto,
  useProdutos,
} from '../hooks/useProdutos'
import { useUnidadesParaProduto } from '../hooks/useConsultasOperacionais'
import { useToast } from '../hooks/useToast'
import { formatarMoeda, paraNumero } from '../utils/moeda'

interface FormState {
  codigo: string
  ean13: string
  embalagens: EmbalagemForm[]
  nome: string
  descricao: string
  unidadeMedidaId: string
  controlaLote: boolean
  estoqueMinimo: string
  precoVenda: string
}

const EMPTY_FORM: FormState = {
  codigo: '',
  ean13: '',
  embalagens: [],
  nome: '',
  descricao: '',
  unidadeMedidaId: '',
  controlaLote: false,
  estoqueMinimo: '',
  precoVenda: '',
}

const FORMATO_GTIN = /^(?:[0-9]{8}|[0-9]{12,14})$/
const FORMATO_CODIGO_INTERNO = /^[0-9]{1,32}$/

// Filtro ativo/inativo da listagem. '' = todos.
type FiltroAtivo = '' | 'true' | 'false'

const EMPTY_FILTRO: FiltroAtivo = 'true'

function filtroToParam(filtro: FiltroAtivo): boolean | undefined {
  if (filtro === 'true') return true
  if (filtro === 'false') return false
  return undefined
}

// Acao de remocao/reativacao resolvida por linha.
type RemocaoModo = 'inativar' | 'excluir'

interface RemocaoAlvo {
  produto: ProdutoResponse
  modo: RemocaoModo
}

function violationsToMap(violations: Violation[]): Record<string, string> {
  const map: Record<string, string> = {}
  for (const v of violations) {
    if (!map[v.field]) {
      map[v.field] = v.message
    }
  }
  return map
}

/** Estoque baixo quando ha minimo definido e disponivel nao supera o minimo. */
function isEstoqueBaixo(produto: ProdutoResponse): boolean {
  return (
      produto.estoqueMinimo !== null && produto.saldoDisponivel <= produto.estoqueMinimo
  )
}

export function ProdutosPage() {
  const { usuario } = useAuth()
  const [cargaInicial, setCargaInicial] = useState(false)
  const { showToast } = useToast()

  const [filtroAtivo, setFiltroAtivo] = useState<FiltroAtivo>(EMPTY_FILTRO)
  const [busca, setBusca] = useState('')
  const [pagina, setPagina] = useState(0)
  const query = useProdutos(filtroToParam(filtroAtivo), pagina, busca.trim())
  const produtos = query.data?.registros ?? []
  const unidadesQuery = useUnidadesParaProduto()
  const criar = useCriarProduto()
  const atualizar = useAtualizarProduto()
  const excluir = useExcluirProduto()
  const reativar = useReativarProduto()

  const [modalOpen, setModalOpen] = useState(false)
  const [secao, setSecao] = useState<'dados' | 'embalagens'>('dados')
  const proximaEmbalagem = useRef(0)
  const [editing, setEditing] = useState<ProdutoResponse | null>(null)
  const [form, setForm] = useState<FormState>(EMPTY_FORM)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [toRemove, setToRemove] = useState<RemocaoAlvo | null>(null)
  const [toReactivate, setToReactivate] = useState<ProdutoResponse | null>(null)

  const saving = criar.isPending || atualizar.isPending
  const unidadesDisponiveis = new Map<number, UnidadeEmbalagem>(
    (unidadesQuery.data ?? []).map((unidade) => [unidade.id, unidade]),
  )
  if (editing && !unidadesDisponiveis.has(editing.unidadeMedidaId)) {
    unidadesDisponiveis.set(editing.unidadeMedidaId, {
      id: editing.unidadeMedidaId, sigla: editing.unidadeSigla,
      descricao: null,
    })
  }
  for (const embalagem of editing?.embalagens ?? []) {
    if (!unidadesDisponiveis.has(embalagem.unidadeMedidaId)) {
      unidadesDisponiveis.set(embalagem.unidadeMedidaId, {
        id: embalagem.unidadeMedidaId, sigla: embalagem.sigla,
        descricao: null,
      })
    }
  }
  const unidades = [...unidadesDisponiveis.values()]

  function openCreate() {
    setEditing(null)
    setSecao('dados')
    setForm(EMPTY_FORM)
    setFieldErrors({})
    setModalOpen(true)
  }

  function openEdit(produto: ProdutoResponse) {
    setEditing(produto)
    setSecao('dados')
    setForm({
      codigo: produto.codigo,
      ean13: produto.ean13 ?? '',
      embalagens: produto.embalagens.filter((embalagem) => !embalagem.base).map((embalagem) => ({
        chave: proximaEmbalagem.current++,
        ean13: embalagem.ean13,
        indicadorGtin14: null,
        codigoInterno: embalagem.codigoInterno ?? false,
        unidadeMedidaId: String(embalagem.unidadeMedidaId),
        fatorConversao: String(embalagem.fatorConversao),
        palete: embalagem.palete ? {
          unidadeComponenteId: String(embalagem.palete.unidadeComponenteId),
          lastro: String(embalagem.palete.lastro),
          camadas: String(embalagem.palete.camadas),
          alturaCm: embalagem.palete.alturaCm === null ? '' : String(embalagem.palete.alturaCm),
        } : null,
      })),
      nome: produto.nome,
      descricao: produto.descricao ?? '',
      unidadeMedidaId: String(produto.unidadeMedidaId),
      controlaLote: produto.controlaLote ?? false,
      estoqueMinimo: produto.estoqueMinimo === null ? '' : String(produto.estoqueMinimo),
      precoVenda: produto.precoVenda ? String(produto.precoVenda) : '',
    })
    setFieldErrors({})
    setModalOpen(true)
  }

  function closeModal() {
    setModalOpen(false)
    setEditing(null)
    setFieldErrors({})
  }

  function handleApiError(err: unknown, fallback: string) {
    if (err instanceof ApiError) {
      if (err.status === 422 && err.violations.length > 0) {
        const erros = violationsToMap(err.violations)
        const erroEmbalagem = Object.entries(erros).find(([campo]) => campo.startsWith('embalagens'))?.[1]
        setFieldErrors({ ...erros, embalagens: erroEmbalagem ?? erros.ean13 })
        setSecao(erroEmbalagem || erros.ean13 ? 'embalagens' : 'dados')
        return
      }
      showToast(err.message, 'error')
      return
    }
    showToast(fallback, 'error')
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    setFieldErrors({})

    const estoqueMinimoTrim = form.estoqueMinimo.trim()
    const ean13 = form.ean13.trim()
    if (!form.unidadeMedidaId) {
      setFieldErrors({ unidadeMedidaId: 'Selecione a unidade-base do produto.' })
      setSecao('dados')
      return
    }
    if (ean13 && !FORMATO_GTIN.test(ean13)) {
      setFieldErrors({ ean13: 'Informe um GTIN de 8, 12, 13 ou 14 dígitos.' })
      setSecao('embalagens')
      return
    }
    const embalagens = form.embalagens.map((linha) => ({
      unidadeMedidaId: Number(linha.unidadeMedidaId),
      ean13: codigoDaEmbalagem(linha, ean13).trim(),
      codigoInterno: linha.codigoInterno,
      fatorConversao: Number(linha.fatorConversao),
      palete: linha.palete ? {
        unidadeComponenteId: Number(linha.palete.unidadeComponenteId),
        lastro: Number(linha.palete.lastro),
        camadas: Number(linha.palete.camadas),
        alturaCm: paraNumero(linha.palete.alturaCm),
      } : null,
    }))
    const embalagemInvalida = embalagens.find((linha) => !linha.unidadeMedidaId
        || !(linha.codigoInterno ? FORMATO_CODIGO_INTERNO : FORMATO_GTIN).test(linha.ean13))
    if (embalagemInvalida) {
      let mensagem = 'Selecione a unidade de medida de cada embalagem.'
      if (embalagemInvalida.unidadeMedidaId) {
        mensagem = embalagemInvalida.codigoInterno
          ? 'Informe um código interno numérico de até 32 dígitos.'
          : 'Informe um GTIN de 8, 12, 13 ou 14 dígitos. Para uma etiqueta interna, marque Código interno.'
      }
      setFieldErrors({ embalagens: mensagem })
      setSecao('embalagens')
      return
    }
    const inteiroPositivo = (valor: number) => Number.isInteger(valor) && valor > 0 && valor <= 2147483647
    if (embalagens.some((linha) => !inteiroPositivo(linha.fatorConversao))) {
      setFieldErrors({ embalagens: 'Informe a quantidade inteira de unidades-base em cada embalagem.' })
      setSecao('embalagens')
      return
    }
    if (embalagens.some(({ palete }) => palete &&
        (!palete.unidadeComponenteId || !inteiroPositivo(palete.lastro) || !inteiroPositivo(palete.camadas)))) {
      setFieldErrors({ embalagens: 'Informe a unidade que compõe o palete, o lastro e o número de camadas.' })
      setSecao('embalagens')
      return
    }
    const body: CadastroProdutoRequest = {
      codigo: form.codigo.trim(),
      ean13,
      embalagens,
      nome: form.nome.trim(),
      descricao: form.descricao.trim() ? form.descricao.trim() : undefined,
      unidadeMedidaId: Number(form.unidadeMedidaId),
      controlaLote: form.controlaLote,
      estoqueMinimo: estoqueMinimoTrim === '' ? null : Number(estoqueMinimoTrim),
      // Vazio = mantem o valor atual (o recebimento tambem atualiza este valor).
      precoVenda: paraNumero(form.precoVenda),
    }

    try {
      if (editing) {
        await atualizar.mutateAsync({ id: editing.id, body })
        showToast('Produto atualizado.', 'success')
      } else {
        await criar.mutateAsync(body)
        showToast('Produto criado.', 'success')
      }
      closeModal()
    } catch (err) {
      handleApiError(err, 'Nao foi possivel salvar o produto.')
    }
  }

  async function handleRemove() {
    if (!toRemove) {
      return
    }
    const { produto, modo } = toRemove
    try {
      await excluir.mutateAsync(produto.id)
      showToast(modo === 'inativar' ? 'Produto inativado.' : 'Produto excluido.', 'success')
    } catch (err) {
      handleApiError(
          err,
          modo === 'inativar'
              ? 'Nao foi possivel inativar o produto.'
              : 'Nao foi possivel excluir o produto.',
      )
    } finally {
      setToRemove(null)
    }
  }

  // Reativacao: endpoint dedicado POST /api/produtos/{id}/reativar (ativo = true).
  async function handleReactivate() {
    if (!toReactivate) {
      return
    }
    const produto = toReactivate
    try {
      await reativar.mutateAsync(produto.id)
      showToast('Produto reativado.', 'success')
    } catch (err) {
      handleApiError(err, 'Nao foi possivel reativar o produto.')
    } finally {
      setToReactivate(null)
    }
  }

  return (
      <section className="page">
        <PageHeader title="Produtos" icon={Package}>
          {usuario?.perfil === 'SUPERVISOR' && <Button variant="secondary" onClick={() => setCargaInicial(true)}>Carga inicial CSV</Button>}
          <Button
              variant="primary"
              onClick={openCreate}
              iconLeft={<Plus size={16} aria-hidden="true" />}
          >
            Novo produto
          </Button>
        </PageHeader>
        {cargaInicial && <CargaInicialDialog onClose={() => setCargaInicial(false)} />}

        <p className="page__hint">
          O monitoramento de saldos e movimentacoes vive na tela Estoque. Aqui o foco e
          o cadastro dos dados do produto.
        </p>

        <div className="filters">
          <label className="field">
            <span className="field__label">Buscar produto</span>
            <input className="field__input" type="search" placeholder="SKU, nome ou código de barras" value={busca}
              maxLength={160} onChange={(e) => { setBusca(e.target.value); setPagina(0) }} />
          </label>
          <div className="field">
            <label className="field__label" htmlFor="filtro-ativo">
              Situacao
            </label>
            <select
                id="filtro-ativo"
                className="field__input"
                value={filtroAtivo}
                onChange={(e) => { setFiltroAtivo(e.target.value as FiltroAtivo); setPagina(0) }}
            >
              <option value="true">Ativos</option>
              <option value="false">Inativos</option>
              <option value="">Todos</option>
            </select>
          </div>
        </div>

        {query.isLoading && <Spinner label="Carregando produtos..." />}

        {query.isError && (
            <ErrorState
                message="Nao foi possivel carregar os produtos."
                onRetry={() => query.refetch()}
            />
        )}

        {query.isSuccess && produtos.length === 0 && (
            <EmptyState
                title="Nenhum produto"
                message={busca.trim() || pagina > 0 ? 'Ajuste os filtros ou volte à página anterior.' : 'Cadastre o primeiro produto.'}
                action={
                  <Button
                      variant="primary"
                      onClick={openCreate}
                      iconLeft={<Plus size={16} aria-hidden="true" />}
                  >
                    Novo produto
                  </Button>
                }
            />
        )}

        {query.isSuccess && produtos.length > 0 && (
            <TablePanel title="Produtos cadastrados" count={produtos.length}>
              <table className="table table--cards" role="table">
                <thead>
                <tr>
                  <th>Código</th>
                  <th>Nome</th>
                  <th>GTIN</th>
                  <th>Unid.</th>
                  <th className="table__num">Físico</th>
                  <th className="table__num">Reservado</th>
                  <th className="table__num">Disponível</th>
                  <th className="table__num">Min.</th>
                  <th className="table__num">Preço de venda</th>
                  <th>Situação</th>
                  <th className="table__actions-col">Ações</th>
                </tr>
                </thead>
                <tbody>
                {produtos.map((produto) => {
                  const baixo = produto.ativo && isEstoqueBaixo(produto)
                  const temEstoque = produto.saldoFisico > 0
                  return (
                      <tr key={produto.id} className={baixo ? 'row--alert' : undefined}>
                        <td data-label="Código"><span className="table__identifier">{produto.codigo}</span></td>
                        <td className="table__identity" data-label="Nome">{produto.nome}</td>
                        <td data-label="GTIN">{produto.ean13 || '—'}</td>
                        <td data-label="Unidade">{produto.unidadeSigla}</td>
                        <td className="table__num" data-label="Físico">{produto.saldoFisico}</td>
                        <td className="table__num" data-label="Reservado">{produto.saldoReservado}</td>
                        <td className="table__num" data-label="Disponível">
                          {produto.saldoDisponivel}
                          {baixo && (
                              <span className="badge badge--warning" style={{ marginLeft: 8 }}>
                          Estoque baixo
                        </span>
                          )}
                        </td>
                        <td className="table__num" data-label="Mínimo">{produto.estoqueMinimo ?? '-'}</td>
                        <td className="table__num" data-label="Preço de venda">{formatarMoeda(produto.precoVenda)}</td>
                        <td data-label="Situação">
                          <StatusBadge status={produto.ativo ? 'ATIVO' : 'INATIVO'} />

                        </td>
                        <td className="table__actions">
                          <button
                              type="button"
                              className="icon-btn"
                              aria-label={`Editar produto ${produto.codigo}`}
                              onClick={() => openEdit(produto)}
                          >
                            <Pencil size={16} aria-hidden="true" />
                          </button>
                          {produto.ativo ? (
                              <button
                                  type="button"
                                  className="icon-btn icon-btn--danger"
                                  aria-label={
                                    temEstoque
                                        ? `Inativar produto ${produto.codigo}`
                                        : `Excluir produto ${produto.codigo}`
                                  }
                                  title={temEstoque ? 'Inativar' : 'Excluir'}
                                  onClick={() =>
                                      setToRemove({
                                        produto,
                                        modo: temEstoque ? 'inativar' : 'excluir',
                                      })
                                  }
                              >
                                <Trash2 size={16} aria-hidden="true" />
                              </button>
                          ) : (
                              <button
                                  type="button"
                                  className="icon-btn"
                                  aria-label={`Reativar produto ${produto.codigo}`}
                                  title="Reativar"
                                  onClick={() => setToReactivate(produto)}
                              >
                                <RotateCcw size={16} aria-hidden="true" />
                              </button>
                          )}
                        </td>
                      </tr>
                  )
                })}
                </tbody>
              </table>
            </TablePanel>
        )}
        <PaginacaoLista pagina={pagina} temMais={query.data?.temMais} carregando={query.isFetching} mudar={setPagina} />

        <Modal
            open={modalOpen}
            title={editing ? 'Editar produto' : 'Novo produto'}
            size="wide"
            onClose={closeModal}
            footer={
              <>
                <Button variant="secondary" onClick={closeModal}>
                  Cancelar
                </Button>
                <Button
                    type="submit"
                    form="produto-form"
                    variant="primary"
                    loading={saving}
                >
                  {saving ? 'Salvando...' : 'Salvar'}
                </Button>
              </>
            }
        >
          <form id="produto-form" className="form form--grid" onSubmit={handleSubmit} noValidate>
            <div className="field--wide produto-form__secoes" role="group" aria-label="Seções do cadastro">
              <Button variant={secao === 'dados' ? 'primary' : 'secondary'} aria-pressed={secao === 'dados'}
                  onClick={() => setSecao('dados')}>Dados gerais</Button>
              <Button variant={secao === 'embalagens' ? 'primary' : 'secondary'} aria-pressed={secao === 'embalagens'}
                  onClick={() => setSecao('embalagens')}>Unidades e EANs</Button>
            </div>
            {secao === 'dados' ? <>
            <div className="field">
              <label className="field__label" htmlFor="produto-codigo">
                Código *
              </label>
              <input
                  id="produto-codigo"
                  className="field__input"
                  type="text"
                  required
                  value={form.codigo}
                  aria-invalid={Boolean(fieldErrors.codigo)}
                  aria-describedby={fieldErrors.codigo ? 'produto-codigo-error' : undefined}
                  onChange={(e) => setForm((f) => ({ ...f, codigo: e.target.value }))}
              />
              <FieldError id="produto-codigo-error" message={fieldErrors.codigo} />
            </div>

            <div className="field">
              <label className="field__label" htmlFor="produto-nome">
                Nome *
              </label>
              <input
                  id="produto-nome"
                  className="field__input"
                  type="text"
                  required
                  value={form.nome}
                  aria-invalid={Boolean(fieldErrors.nome)}
                  aria-describedby={fieldErrors.nome ? 'produto-nome-error' : undefined}
                  onChange={(e) => setForm((f) => ({ ...f, nome: e.target.value }))}
              />
              <FieldError id="produto-nome-error" message={fieldErrors.nome} />
            </div>

            <div className="field">
              <label className="field__label" htmlFor="produto-descricao">
                Descrição
              </label>
              <input
                  id="produto-descricao"
                  className="field__input"
                  type="text"
                  value={form.descricao}
                  aria-invalid={Boolean(fieldErrors.descricao)}
                  aria-describedby={
                    fieldErrors.descricao ? 'produto-descricao-error' : undefined
                  }
                  onChange={(e) => setForm((f) => ({ ...f, descricao: e.target.value }))}
              />
              <FieldError id="produto-descricao-error" message={fieldErrors.descricao} />
            </div>

            <div className="field">
              <label className="field__label" htmlFor="produto-unidade">
                Unidade-base *
              </label>
              <select
                  id="produto-unidade"
                  className="field__input"
                  required
                  value={form.unidadeMedidaId}
                  aria-invalid={Boolean(fieldErrors.unidadeMedidaId)}
                  aria-describedby={
                    fieldErrors.unidadeMedidaId ? 'produto-unidade-error' : undefined
                  }
                  onChange={(e) =>
                      setForm((f) => ({ ...f, unidadeMedidaId: e.target.value }))
                  }
              >
                <option value="" disabled>
                  {unidadesQuery.isLoading
                      ? 'Carregando unidades...'
                      : 'Selecione uma unidade'}
                </option>
                {unidades.map((u) => (
                    <option key={u.id} value={u.id}>
                      {u.sigla}
                      {u.descricao ? ` - ${u.descricao}` : ''}
                    </option>
                ))}
              </select>
              <FieldError
                  id="produto-unidade-error"
                  message={fieldErrors.unidadeMedidaId}
              />
            </div>

            <div className="field">
              <label className="field__label" htmlFor="produto-estoque-minimo">
                Estoque mínimo
              </label>
              <input
                  id="produto-estoque-minimo"
                  className="field__input"
                  type="number"
                  min={0}
                  placeholder="Padrão da estratégia"
                  value={form.estoqueMinimo}
                  aria-invalid={Boolean(fieldErrors.estoqueMinimo)}
                  aria-describedby={
                    fieldErrors.estoqueMinimo ? 'produto-estoque-minimo-error' : undefined
                  }
                  onChange={(e) =>
                      setForm((f) => ({ ...f, estoqueMinimo: e.target.value }))
                  }
              />
              <FieldError
                  id="produto-estoque-minimo-error"
                  message={fieldErrors.estoqueMinimo}
              />
              <label className="field__hint">
                <input type="checkbox" checked={form.controlaLote}
                  onChange={(e) => setForm((f) => ({ ...f, controlaLote: e.target.checked }))} />{' '}
                Controlar lote e validade
              </label>
              <FieldError message={fieldErrors.controlaLote} />
              <p className="field__hint">{form.estoqueMinimo === ''
                ? 'Ao salvar em branco, será aplicado o mínimo padrão da unidade.'
                : 'Mínimo informado para este produto: ' + form.estoqueMinimo}</p>
            </div>

            <div className="field">
              <label className="field__label" htmlFor="produto-valor-unitario">
                Preço de venda (R$)
              </label>
              <input
                  id="produto-valor-unitario"
                  className="field__input"
                  type="number"
                  min={0}
                  step="0.01"
                  placeholder="0,00"
                  value={form.precoVenda}
                  aria-invalid={Boolean(fieldErrors.precoVenda)}
                  aria-describedby="produto-valor-unitario-hint produto-valor-unitario-error"
                  onChange={(e) => setForm((f) => ({ ...f, precoVenda: e.target.value }))}
              />
              <p className="field__hint" id="produto-valor-unitario-hint">
                Atualizado automaticamente ao confirmar um recebimento com o valor da nota.
                Os novos pedidos usam este valor.
              </p>
              <FieldError
                  id="produto-valor-unitario-error"
                  message={fieldErrors.precoVenda}
              />
            </div>
            </> : (
              <ProdutoEmbalagensFields
                  baseId={form.unidadeMedidaId}
                  eanBase={form.ean13}
                  unidades={unidades}
                  embalagens={form.embalagens}
                  erro={fieldErrors.embalagens ?? fieldErrors.ean13}
                  onEanBase={(ean13) => setForm((f) => ({
                    ...f, ean13, embalagens: preencherGtin14Pendentes(f.embalagens, ean13),
                  }))}
                  onAdd={() => {
                    const chave = proximaEmbalagem.current++
                    setForm((f) => ({
                      ...f, embalagens: [...f.embalagens, {
                        chave, unidadeMedidaId: '', ean13: '', indicadorGtin14: null,
                        codigoInterno: false, fatorConversao: '', palete: null,
                      }],
                    }))
                  }}
                  onUpdate={(chave, alteracao) => setForm((f) => {
                    const embalagens = f.embalagens.map((item) => item.chave === chave ? { ...item, ...alteracao } : item)
                    const preencher = alteracao.unidadeMedidaId !== undefined || alteracao.codigoInterno === false
                    return { ...f, embalagens: preencher ? preencherGtin14Pendentes(embalagens, f.ean13) : embalagens }
                  })}
                  onRemove={(chave) => setForm((f) => ({
                    ...f, embalagens: f.embalagens.filter((item) => item.chave !== chave),
                  }))}
              />
            )}
          </form>
        </Modal>

        <ConfirmDialog
            open={toRemove !== null}
            title={toRemove?.modo === 'inativar' ? 'Inativar produto' : 'Excluir produto'}
            message={
              toRemove === null
                  ? ''
                  : toRemove.modo === 'inativar'
                      ? `Este produto possui estoque; ele sera inativado (nao excluido). Deseja inativar "${toRemove.produto.codigo}"?`
                      : `Deseja excluir o produto "${toRemove.produto.codigo}"? Esta acao nao pode ser desfeita.`
            }
            confirmLabel={toRemove?.modo === 'inativar' ? 'Inativar' : 'Excluir'}
            onConfirm={handleRemove}
            onCancel={() => setToRemove(null)}
        />

        <ConfirmDialog
            open={toReactivate !== null}
            title="Reativar produto"
            message={
              toReactivate
                  ? `Deseja reativar o produto "${toReactivate.codigo}"?`
                  : ''
            }
            confirmLabel="Reativar"
            onConfirm={handleReactivate}
            onCancel={() => setToReactivate(null)}
        />
      </section>
  )
}
