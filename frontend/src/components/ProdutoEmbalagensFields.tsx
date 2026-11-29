import { Plus, Trash2 } from 'lucide-react'
import type { UnidadeResponse } from '../api/types'
import { gerarGtin14, INDICADORES_GTIN14, primeiroIndicadorLivre } from '../utils/gtin'
import { Button } from './Button'
import { FieldError } from './FieldError'

export type UnidadeEmbalagem = Pick<UnidadeResponse, 'id' | 'sigla' | 'descricao'>

export interface EmbalagemForm {
  chave: number
  unidadeMedidaId: string
  ean13: string
  indicadorGtin14: number | null
  codigoInterno: boolean
  fatorConversao: string
  palete: {
    unidadeComponenteId: string
    lastro: string
    camadas: string
    alturaCm: string
  } | null
}

export function codigoDaEmbalagem(embalagem: EmbalagemForm, eanBase: string): string {
  if (embalagem.indicadorGtin14 === null) return embalagem.ean13
  return gerarGtin14(eanBase, embalagem.indicadorGtin14) ?? ''
}

export function preencherGtin14Pendentes(embalagens: EmbalagemForm[], eanBase: string): EmbalagemForm[] {
  const ocupados = new Set(embalagens.map((embalagem) => codigoDaEmbalagem(embalagem, eanBase).trim()))
  return embalagens.map((embalagem) => {
    if (!embalagem.unidadeMedidaId || embalagem.ean13.trim()
        || embalagem.codigoInterno || embalagem.indicadorGtin14 !== null) return embalagem
    const indicador = primeiroIndicadorLivre(eanBase, ocupados)
    if (indicador === null) return embalagem

    const preenchida = { ...embalagem, indicadorGtin14: indicador }
    ocupados.add(codigoDaEmbalagem(preenchida, eanBase))
    return preenchida
  })
}

interface Props {
  baseId: string
  eanBase: string
  unidades: UnidadeEmbalagem[]
  embalagens: EmbalagemForm[]
  erro?: string
  onEanBase: (ean: string) => void
  onAdd: () => void
  onUpdate: (chave: number, atualizacao: Partial<EmbalagemForm>) => void
  onRemove: (chave: number) => void
}

export function ProdutoEmbalagensFields({
  baseId, eanBase, unidades, embalagens, erro, onEanBase, onAdd, onUpdate, onRemove,
}: Props) {
  const base = unidades.find((unidade) => String(unidade.id) === baseId)
  const gtinBaseValidoParaGerar = gerarGtin14(eanBase, 1) !== null

  return (
    <div className="field--wide form">
      <p className="field__hint">
        O estoque e a nota usam a unidade-base. Informe o código de barras de cada embalagem
        e quantas unidades-base ela contém neste produto.
      </p>
      <div className="field">
        <label className="field__label" htmlFor="produto-ean13">
          GTIN da unidade-base {base ? `(${base.sigla})` : ''}
        </label>
        <input id="produto-ean13" className="field__input" inputMode="numeric"
            value={eanBase} onChange={(event) => onEanBase(event.target.value)} />
        <p className="field__hint">GTIN de 8, 12, 13 ou 14 dígitos. Uma leitura soma 1 na unidade-base.</p>
      </div>
      {embalagens.map((embalagem) => {
        const unidade = unidades.find((opcao) => String(opcao.id) === embalagem.unidadeMedidaId)
        const codigo = codigoDaEmbalagem(embalagem, eanBase)
        const ocupados = new Set(embalagens.filter((item) => item.chave !== embalagem.chave)
          .map((item) => codigoDaEmbalagem(item, eanBase).trim()))
        const indicadorLivre = primeiroIndicadorLivre(eanBase, ocupados)
        const { palete } = embalagem
        const componentes = embalagens.filter((item) =>
          item.chave !== embalagem.chave && item.unidadeMedidaId && !item.palete)
        const componente = componentes.find((item) => item.unidadeMedidaId === palete?.unidadeComponenteId)
        const fatorComponente = palete?.unidadeComponenteId === baseId ? 1 : Number(componente?.fatorConversao)
        const lastro = Number(palete?.lastro)
        const camadas = Number(palete?.camadas)
        const calculado = lastro * camadas * fatorComponente
        const calculoValido = [lastro, camadas, fatorComponente].every((numero) => Number.isInteger(numero) && numero > 0)
          && calculado <= 2147483647
        return (
          <fieldset key={embalagem.chave} className="items-fieldset embalagem-config">
            <legend className="field__label">{unidade?.sigla ?? 'Embalagem adicional'}</legend>
            <div className="embalagem-config__campos">
              <label className="field">
                <span className="field__label">Unidade de medida</span>
                <select className="field__input" value={embalagem.unidadeMedidaId}
                    onChange={(event) => onUpdate(embalagem.chave, { unidadeMedidaId: event.target.value })}>
                  <option value="">Selecione a unidade</option>
                  {unidades.filter((opcao) => String(opcao.id) !== baseId || opcao.id === unidade?.id)
                    .map((opcao) => <option key={opcao.id} value={opcao.id}>{opcao.sigla}</option>)}
                </select>
              </label>
              <label className="field">
                <span className="field__label">{embalagem.codigoInterno ? 'Código de barras' : 'GTIN (EAN/UPC)'}</span>
                <input className="field__input" inputMode="numeric" value={codigo}
                    onChange={(event) => onUpdate(embalagem.chave, { ean13: event.target.value, indicadorGtin14: null })} />
              </label>
              <label className="field">
                <span className="field__label">{base ? `Fator em ${base.sigla}` : 'Fator na unidade-base'}</span>
                <input className="field__input" type="number" min={1} step={1} placeholder="Ex. 48"
                    value={embalagem.fatorConversao}
                    onChange={(event) => onUpdate(embalagem.chave, { fatorConversao: event.target.value })} />
              </label>
              <button type="button" className="icon-btn icon-btn--danger" onClick={() => onRemove(embalagem.chave)}
                  aria-label={`Remover ${unidade?.sigla ?? 'embalagem'}`} title="Remover embalagem">
                <Trash2 size={16} aria-hidden="true" />
              </button>
            </div>
            {!embalagem.codigoInterno && unidade && (
              embalagem.indicadorGtin14 !== null ? (
                <div className="embalagem-config__gtin">
                  <label className="field">
                    <span className="field__label">Indicador GTIN-14</span>
                    <select className="field__input" value={embalagem.indicadorGtin14}
                        onChange={(event) => onUpdate(embalagem.chave, { indicadorGtin14: Number(event.target.value) })}>
                      {INDICADORES_GTIN14.map((indicador) => (
                        <option key={indicador} value={indicador} disabled={indicador !== embalagem.indicadorGtin14
                          && ocupados.has(gerarGtin14(eanBase, indicador) ?? '')}>
                          {indicador}
                        </option>
                      ))}
                    </select>
                  </label>
                  <p className="field__hint">
                    {gtinBaseValidoParaGerar
                      ? 'O indicador recalcula o dígito verificador. Confira o GTIN sugerido com a embalagem do fornecedor.'
                      : 'Informe um GTIN de 8, 12 ou 13 dígitos válido na unidade-base para gerar a sugestão.'}
                  </p>
                </div>
              ) : indicadorLivre !== null ? (
                <div>
                  <Button variant="secondary" size="sm" onClick={() =>
                    onUpdate(embalagem.chave, { ean13: '', indicadorGtin14: indicadorLivre })}>
                    Gerar GTIN-14
                  </Button>
                </div>
              ) : !codigo.trim() && (
                <p className="field__hint">
                  {gtinBaseValidoParaGerar
                    ? 'Os indicadores de 1 a 8 já estão em uso neste produto. Digite o GTIN da embalagem.'
                    : 'Informe um GTIN de 8, 12 ou 13 dígitos válido na unidade-base ou digite o código da embalagem.'}
                </p>
              )
            )}
            <label className="field field--checkbox">
              <input type="checkbox" checked={embalagem.codigoInterno} onChange={(event) =>
                onUpdate(embalagem.chave, {
                  codigoInterno: event.target.checked, ean13: codigo, indicadorGtin14: null,
                })} />
              <span className="field__label">Código interno</span>
            </label>
            {embalagem.codigoInterno && (
              <p className="field__hint">Use o número exato da etiqueta interna, com até 32 dígitos.</p>
            )}
            <label className="field field--checkbox">
              <input type="checkbox" checked={palete !== null} onChange={(event) => onUpdate(embalagem.chave, {
                palete: event.target.checked ? { unidadeComponenteId: '', lastro: '', camadas: '', alturaCm: '' } : null,
              })} />
              <span className="field__label">Configurar composição de palete</span>
            </label>
            {palete && (
              <div className="form">
                <div className="embalagem-config__palete">
                  <label className="field">
                    <span className="field__label">Embalagem que compõe o palete</span>
                    <select className="field__input" value={palete.unidadeComponenteId} onChange={(event) =>
                      onUpdate(embalagem.chave, { palete: { ...palete, unidadeComponenteId: event.target.value } })}>
                      <option value="">Selecione</option>
                      {base && <option value={base.id}>{base.sigla} (base)</option>}
                      {componentes.map((item) => (
                        <option key={item.chave} value={item.unidadeMedidaId}>
                          {unidades.find((medida) => String(medida.id) === item.unidadeMedidaId)?.sigla}
                        </option>
                      ))}
                    </select>
                  </label>
                  <label className="field">
                    <span className="field__label">Lastro (por camada)</span>
                    <input className="field__input" type="number" min={1} step={1} value={palete.lastro}
                        onChange={(event) => onUpdate(embalagem.chave, { palete: { ...palete, lastro: event.target.value } })} />
                  </label>
                  <label className="field">
                    <span className="field__label">Número de camadas</span>
                    <input className="field__input" type="number" min={1} step={1} value={palete.camadas}
                        onChange={(event) => onUpdate(embalagem.chave, { palete: { ...palete, camadas: event.target.value } })} />
                  </label>
                  <label className="field">
                    <span className="field__label">Altura total (cm)</span>
                    <input className="field__input" type="number" min={0.01} step={0.01} value={palete.alturaCm}
                        onChange={(event) => onUpdate(embalagem.chave, { palete: { ...palete, alturaCm: event.target.value } })} />
                  </label>
                </div>
                {calculoValido && (
                  <div className="produto-form__secoes">
                    <p className="field__hint">O lastro e as camadas totalizam <strong>{calculado} {base?.sigla}</strong>.</p>
                    <Button variant="secondary" size="sm" onClick={() => onUpdate(embalagem.chave, { fatorConversao: String(calculado) })}>
                      Usar total calculado
                    </Button>
                  </div>
                )}
              </div>
            )}
          </fieldset>
        )
      })}
      <div>
        <Button variant="secondary" disabled={!baseId} onClick={onAdd}
            iconLeft={<Plus size={16} aria-hidden="true" />}>
          Adicionar embalagem
        </Button>
        {!baseId && <p className="field__hint">Selecione a unidade-base em Dados gerais.</p>}
      </div>
      <FieldError message={erro} />
    </div>
  )
}
