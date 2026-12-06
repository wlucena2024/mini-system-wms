import { useState, type FormEvent } from 'react'
import { useMutation } from '@tanstack/react-query'
import { ClipboardList } from 'lucide-react'
import { postCsv } from '../api/client'
import { Button } from '../components/Button'
import { PageHeader } from '../components/PageHeader'
import { PaginacaoLista } from '../components/PaginacaoLista'
import { TablePanel } from '../components/TablePanel'

const situacoes = { IGUAL: 'Igual', DIVERGENTE: 'Divergente', APENAS_ERP: 'Apenas no ERP', APENAS_WMS: 'Apenas no WMS' }
type Situacao = keyof typeof situacoes
interface Linha {
  sku: string
  lote: string | null
  saldoErp: number | null
  saldoWms: number | null
  diferenca: number
  situacao: Situacao
}
interface Resultado { unidade: string; linhas: Linha[]; erros: { linha: number; mensagem: string }[] }
const LIMITE = 50

function csvTexto(valor: string | null) {
  if (valor === null) return ''
  const seguro = /^[\t\r\n]|^\s*[=+\-@]/.test(valor) ? "'" + valor : valor
  return '"' + seguro.replace(/"/g, '""') + '"'
}

function baixarCsv(nome: string, conteudo: string) {
  const url = URL.createObjectURL(new Blob(['\ufeff', conteudo], { type: 'text/csv;charset=utf-8' }))
  const link = document.createElement('a')
  link.href = url
  link.download = nome
  link.click()
  window.setTimeout(() => URL.revokeObjectURL(url), 1000)
}

export function ConciliacaoEstoquePage() {
  const [arquivo, setArquivo] = useState<File>()
  const [filtro, setFiltro] = useState<'DIFERENCAS' | 'TODOS' | Situacao>('DIFERENCAS')
  const [pagina, setPagina] = useState(0)
  const comparar = useMutation({
    mutationFn: async (selecionado: File) => {
      if (selecionado.size > 1024 * 1024) throw new Error('Selecione um CSV de até 1 MB.')
      return postCsv<Resultado>('/estoque/conciliacao', await selecionado.text())
    },
    onSuccess: () => setPagina(0),
  })
  const resultado = comparar.data
  const linhas = resultado?.linhas ?? []
  const diferencas = linhas.filter((linha) => linha.situacao !== 'IGUAL')
  const exibidas = filtro === 'TODOS' ? linhas : filtro === 'DIFERENCAS' ? diferencas
    : linhas.filter((linha) => linha.situacao === filtro)

  function enviar(evento: FormEvent) {
    evento.preventDefault()
    if (arquivo) comparar.mutate(arquivo)
  }

  function exportar() {
    const dados = diferencas.map((l) => [csvTexto(l.sku), csvTexto(l.lote), l.saldoErp ?? '', l.saldoWms ?? '', l.diferenca, l.situacao].join(';'))
    baixarCsv('divergencias-estoque.csv', ['sku;lote;saldo_erp;saldo_wms;diferenca_wms_erp;situacao', ...dados].join('\r\n'))
  }

  return <section className="page">
    <PageHeader title="Conciliação de estoque" icon={ClipboardList} />
    <form className="panel" onSubmit={enviar}>
      <p>Compare os saldos físicos da mesma unidade e do mesmo momento nos dois sistemas.</p>
      <div className="filters__actions">
        <Button variant="secondary" onClick={() => baixarCsv('modelo-saldos-erp.csv', 'sku;saldo\r\n')}>Modelo por SKU</Button>
        <Button variant="secondary" onClick={() => baixarCsv('modelo-saldos-lotes-erp.csv', 'sku;lote;saldo\r\n')}>Modelo com lote</Button>
      </div>
      <label className="field">
        <span className="field__label">CSV do ERP</span>
        <input className="field__input" type="file" accept=".csv,text/csv" required disabled={comparar.isPending}
          onChange={(e) => { setArquivo(e.target.files?.[0]); comparar.reset(); setPagina(0) }} />
      </label>
      <p className="field__hint">CSV UTF-8 separado por ponto e vírgula. Use lote em todas as linhas do SKU ou informe somente o saldo total.</p>
      <Button type="submit" disabled={!arquivo} loading={comparar.isPending}>Comparar saldos</Button>
      {comparar.error && <p className="field-error" role="alert">{comparar.error.message}</p>}
      {Boolean(resultado?.erros.length) && <ul className="field-error" role="alert">{resultado?.erros.map((erro, indice) =>
        <li key={indice}>Linha {erro.linha} · {erro.mensagem}</li>)}</ul>}
    </form>
    {resultado && resultado.erros.length === 0 && <TablePanel title={'Resultado · ' + resultado.unidade} count={exibidas.length}>
      <p>{linhas.length - diferencas.length} saldos iguais · {diferencas.length} diferenças</p>
      <div className="filters">
        <label className="field"><span className="field__label">Exibir</span>
          <select className="field__input" value={filtro} onChange={(e) => {
            setFiltro(e.target.value as typeof filtro); setPagina(0)
          }}>
            <option value="DIFERENCAS">Todas as diferenças</option><option value="TODOS">Todos os saldos</option>
            {Object.entries(situacoes).map(([valor, label]) => <option key={valor} value={valor}>{label}</option>)}
          </select>
        </label>
        <Button variant="secondary" disabled={diferencas.length === 0} onClick={exportar}>Baixar divergências</Button>
      </div>
      {exibidas.length === 0 ? <p>Nenhum saldo com este filtro.</p> : <table className="table">
        <thead><tr><th>SKU</th><th>Lote</th><th>ERP</th><th>WMS</th><th>WMS − ERP</th><th>Situação</th></tr></thead>
        <tbody>{exibidas.slice(pagina * LIMITE, (pagina + 1) * LIMITE).map((linha) => <tr key={JSON.stringify([linha.sku, linha.lote])}>
          <td>{linha.sku}</td><td>{linha.lote ?? '—'}</td><td>{linha.saldoErp ?? '—'}</td><td>{linha.saldoWms ?? '—'}</td>
          <td>{linha.diferenca > 0 ? '+' : ''}{linha.diferenca}</td><td>{situacoes[linha.situacao]}</td>
        </tr>)}</tbody>
      </table>}
      <PaginacaoLista pagina={pagina} temMais={(pagina + 1) * LIMITE < exibidas.length} carregando={false} mudar={setPagina} />
    </TablePanel>}
  </section>
}
