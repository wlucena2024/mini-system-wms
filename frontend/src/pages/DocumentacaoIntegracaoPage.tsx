import { useQuery } from '@tanstack/react-query'
import { ArrowDownLeft, ArrowUpRight, BookOpen, ChevronDown, Code2, Copy, FileJson, KeyRound, Search, Terminal } from 'lucide-react'
import { useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import {
  buscarContratoIntegracao, exemploCurl, expandirEsquema, listarEventosDocumentados, listarRotasDocumentadas,
  resolverReferencia, tipoEsquema, URL_SWAGGER_INTEGRACAO,
} from '../api/documentacaoIntegracao'
import type { ContratoIntegracao, ParametroApi, RotaDocumentada } from '../api/documentacaoIntegracao'
import { EVENTOS_INTEGRACAO } from '../api/integracoes'
import type { EventoIntegracao } from '../api/integracoes'
import { ErrorState } from '../components/ErrorState'
import { PageHeader } from '../components/PageHeader'
import { Spinner } from '../components/Spinner'
import { useToast } from '../hooks/useToast'
import './DocumentacaoIntegracaoPage.css'

const LOCAL_PARAMETRO: Record<string, string> = { path: 'Rota', query: 'Consulta', header: 'Cabeçalho', cookie: 'Cookie' }

const normalizarBusca = (texto: string) => texto.normalize('NFD').replace(/\p{M}/gu, '').toLocaleLowerCase('pt-BR')
const nomeEvento = (nome: string) => EVENTOS_INTEGRACAO[nome as EventoIntegracao] ?? nome
const formatarJson = (valor: unknown) => JSON.stringify(valor, null, 2)
const ordemStatus = (codigo: string) => Number.parseInt(codigo.padEnd(3, '0').replace(/X/g, '0'), 10) || 999

function TextoContrato({ texto }: { texto: string }) {
  return <>{texto.split('`').map((trecho, i) => i % 2 ? <code key={i}>{trecho}</code> : trecho)}</>
}

function Copiar({ valor, legenda }: { valor: string; legenda: string }) {
  const { showToast } = useToast()

  async function copiar() {
    try {
      await navigator.clipboard.writeText(valor)
      showToast('Copiado para a área de transferência.', 'success')
    } catch {
      showToast('Não foi possível copiar. Selecione o texto para copiá-lo.', 'error')
    }
  }

  return <button type="button" className="api-docs-copy" onClick={copiar} aria-label={legenda} title={legenda}>
    <Copy size={14} aria-hidden="true" /> <span>Copiar</span>
  </button>
}

function Codigo({ titulo, texto, json = true }: { titulo: string; texto: string; json?: boolean }) {
  const partes = json ? texto.split(/("(?:\\.|[^"\\])*"(?=\s*:)|"(?:\\.|[^"\\])*"|\b(?:true|false|null|-?\d+(?:\.\d+)?)\b)/g) : [texto]
  return <div className="api-docs-code">
    <div className="api-docs-code__toolbar">
      <span>{json ? <Code2 size={15} /> : <Terminal size={15} />} {titulo}</span>
      <Copiar valor={texto} legenda={`Copiar ${titulo}`} />
    </div>
    <pre tabIndex={0} aria-label={titulo}><code>{partes.map((parte, i) => (
      i % 2 ? <span className={parte.startsWith('"') ? (partes[i + 1]?.trimStart().startsWith(':') ? 'api-docs-code__key' : 'api-docs-code__string') : 'api-docs-code__value'} key={i}>{parte}</span> : parte
    ))}</code></pre>
  </div>
}

function Metodo({ metodo }: { metodo: string }) {
  return <span className={`api-docs-method api-docs-method--${metodo.toLowerCase()}`}>{metodo}</span>
}

function Parametros({ parametros }: { parametros: ParametroApi[] }) {
  if (!parametros.length) return null
  return <section className="api-docs-section">
    <h3>Parâmetros</h3>
    <ul className="api-docs-params">
      {parametros.map((parametro) => <li key={`${parametro.in}:${parametro.name}`}>
        <div>
          <code>{parametro.name}</code>
          <span>{[LOCAL_PARAMETRO[parametro.in] ?? parametro.in, tipoEsquema(parametro.schema)].filter(Boolean).join(' · ')}</span>
        </div>
        <p>{parametro.description}</p>
        {parametro.required && <span className="api-docs-required">Obrigatório</span>}
      </li>)}
    </ul>
  </section>
}

function Respostas({ contrato, rota }: { contrato: ContratoIntegracao; rota: RotaDocumentada }) {
  return <section className="api-docs-section">
    <h3>Respostas HTTP</h3>
    <div className="api-docs-responses">
      {Object.entries(rota.operacao.responses).sort(([a], [b]) => ordemStatus(a) - ordemStatus(b)).map(([codigo, item]) => {
        const resposta = resolverReferencia(contrato, item)
        if (!resposta) return null
        const conteudo = resposta.content?.['application/json']
        const rotulo = <>
          <code className={`api-docs-status api-docs-status--${codigo[0]}`}>{codigo === 'default' ? 'Demais' : codigo}</code>
          <span>{resposta.description}</span>
        </>
        return conteudo?.schema || conteudo?.example !== undefined
          ? <details key={codigo}>
            <summary>{rotulo}<ChevronDown size={15} aria-hidden="true" /></summary>
            <Codigo titulo={conteudo.example === undefined ? `Modelo da resposta ${codigo}` : `Exemplo da resposta ${codigo}`} texto={formatarJson(conteudo.example === undefined ? expandirEsquema(contrato, conteudo.schema) : conteudo.example)} />
          </details>
          : <div key={codigo} className="api-docs-response">{rotulo}</div>
      })}
    </div>
  </section>
}

function OperacaoEntrada({ contrato, rota, urlBase }: { contrato: ContratoIntegracao; rota: RotaDocumentada; urlBase: string }) {
  const [formato, setFormato] = useState<'curl' | 'json'>('curl')
  const { operacao, metodo, caminho } = rota
  const parametros = (operacao.parameters ?? []).flatMap((item) => resolverReferencia(contrato, item) ?? [])
  const corpo = resolverReferencia(contrato, operacao.requestBody)
  const json = corpo?.content['application/json']
  const escopo = operacao['x-pontewms-escopo']
  return <>
    <header className="api-docs-detail__header">
      <div className="api-docs-detail__category">{operacao.tags?.[0]}{escopo && <span>Escopo <code>{escopo}</code></span>}</div>
      <h2>{operacao.summary}</h2>
      {operacao.description && <p><TextoContrato texto={operacao.description} /></p>}
      <div className="api-docs-url"><Metodo metodo={metodo} /><code>{caminho}</code><Copiar valor={urlBase.replace(/\/$/, '') + caminho} legenda="Copiar URL da rota" /></div>
    </header>
    <section className="api-docs-section">
      <div className="api-docs-section__heading">
        <h3>Exemplo de requisição</h3>
        {json?.example !== undefined && <div className="api-docs-switch" aria-label="Formato do exemplo">
          <button type="button" aria-pressed={formato === 'curl'} onClick={() => setFormato('curl')}>cURL</button>
          <button type="button" aria-pressed={formato === 'json'} onClick={() => setFormato('json')}>JSON</button>
        </div>}
      </div>
      {formato === 'json' && json?.example !== undefined
        ? <Codigo titulo="Corpo da requisição" texto={formatarJson(json.example)} />
        : <Codigo titulo="cURL" texto={exemploCurl(urlBase, rota, parametros, corpo)} json={false} />}
    </section>
    <Parametros parametros={parametros} />
    {json?.schema && <section className="api-docs-section">
      <details className="api-docs-schema">
        <summary><span>Modelo do corpo</span><span className="api-docs-schema__state">{corpo?.required ? 'Obrigatório' : 'Opcional'}</span><ChevronDown size={15} aria-hidden="true" /></summary>
        <Codigo titulo="Esquema JSON" texto={formatarJson(expandirEsquema(contrato, json.schema))} />
      </details>
    </section>}
    <Respostas contrato={contrato} rota={rota} />
  </>
}

function EventoSaida({ contrato, evento, rotas, rota, selecionarMetodo }: {
  contrato: ContratoIntegracao
  evento: ReturnType<typeof listarEventosDocumentados>[number]
  rotas: RotaDocumentada[]
  rota: RotaDocumentada
  selecionarMetodo: (metodo: RotaDocumentada['metodo']) => string
}) {
  const [formato, setFormato] = useState('application/json')
  const { operacao } = rota
  const parametros = (operacao.parameters ?? []).flatMap((item) => resolverReferencia(contrato, item) ?? [])
  const corpo = resolverReferencia(contrato, operacao.requestBody)
  const formatos = Object.keys(corpo?.content ?? {})
  const tipoConteudo = formatos.includes(formato) ? formato : formatos[0]
  const conteudo = corpo?.content[tipoConteudo]
  const publicado = corpo?.content['application/json']?.example
  const temExemplo = publicado && typeof publicado === 'object' && 'evento' in publicado && publicado.evento === evento.nome
    && conteudo?.example !== undefined
  const form = tipoConteudo === 'application/x-www-form-urlencoded'
  const esquema = expandirEsquema(contrato, form ? conteudo?.schema : evento.esquema)
  const autenticacoes = (operacao.security ?? []).flatMap((seguranca) => {
    const chaves = Object.keys(seguranca)
    if (!chaves.length) return ['Sem autenticação']
    return chaves.flatMap((chave) => {
      const scheme = contrato.components.securitySchemes?.[chave]?.scheme
      return scheme ? [scheme.charAt(0).toUpperCase() + scheme.slice(1)] : []
    })
  })

  return <>
    <header className="api-docs-detail__header">
      <div className="api-docs-detail__category">Evento de saída</div>
      <h2>{nomeEvento(evento.nome)}</h2>
      <div className="api-docs-url"><ArrowUpRight size={17} aria-hidden="true" /><code>{evento.nome}</code><Copiar valor={evento.nome} legenda="Copiar nome do evento" /></div>
      {operacao.description && <p><TextoContrato texto={operacao.description} /></p>}
    </header>
    <section className="api-docs-section">
      <div className="api-docs-section__heading">
        <h3>Entrega no destino</h3>
        <div className="api-docs-switch" aria-label="Método HTTP do webhook">
          {rotas.map(({ metodo }) => <Link key={metodo} to={{ search: selecionarMetodo(metodo) }} aria-current={metodo === rota.metodo ? 'true' : undefined}>{metodo}</Link>)}
        </div>
      </div>
      {autenticacoes.length > 0 && <p className="api-docs-note">Autenticação configurável · {autenticacoes.join(' · ')}</p>}
    </section>
    <Parametros parametros={parametros} />
    {conteudo && <section className="api-docs-section">
      <div className="api-docs-section__heading">
        <h3>Corpo do evento</h3>
        <label className="api-docs-content-type">
          <span>Content-Type</span>
          <select value={tipoConteudo} onChange={(e) => setFormato(e.target.value)}>
            {formatos.map((tipo) => <option key={tipo} value={tipo}>{tipo}</option>)}
          </select>
        </label>
      </div>
      {form && <p className="api-docs-note">O campo <code>payload</code> contém o evento em JSON serializado.</p>}
      {temExemplo && form
        ? <Codigo titulo="Exemplo do formulário codificado" json={false} texto={new URLSearchParams(conteudo.example as Record<string, string>).toString()} />
        : <Codigo titulo={temExemplo ? 'Exemplo do evento' : 'Modelo do evento'} texto={formatarJson(temExemplo ? conteudo.example : esquema)} />}
      {form && <details className="api-docs-schema">
        <summary><span>Modelo JSON do campo payload</span><ChevronDown size={15} aria-hidden="true" /></summary>
        <Codigo titulo="Esquema do evento" texto={formatarJson(expandirEsquema(contrato, evento.esquema))} />
      </details>}
    </section>}
    <Respostas contrato={contrato} rota={rota} />
  </>
}

function ExploradorIntegracao({ contrato }: { contrato: ContratoIntegracao }) {
  const [params] = useSearchParams()
  const [busca, setBusca] = useState('')
  const modoWebhook = params.get('aba') === 'webhooks'
  const rotas = listarRotasDocumentadas(contrato.paths)
  const rotasWebhook = listarRotasDocumentadas(contrato.webhooks ?? {})
  const eventos = listarEventosDocumentados(contrato)
  const rota = rotas.find(({ operacao }) => operacao.operationId === params.get('operacao')) ?? rotas[0]
  const evento = eventos.find(({ nome }) => nome === params.get('evento')) ?? eventos[0]
  const rotaWebhook = rotasWebhook.find(({ metodo }) => metodo === params.get('metodo')) ?? rotasWebhook[0]
  const filtro = normalizarBusca(busca.trim())
  const rotasFiltradas = rotas.filter(({ metodo, caminho, operacao }) => normalizarBusca(
    [metodo, caminho, operacao.summary, operacao.description, operacao.tags?.join(' ')].join(' '),
  ).includes(filtro))
  const eventosFiltrados = eventos.filter(({ nome }) => normalizarBusca(`${nome} ${nomeEvento(nome)}`).includes(filtro))
  const grupos = new Set(rotasFiltradas.map(({ operacao }) => operacao.tags?.[0] ?? 'Rotas'))
  const urlBase = new URL(contrato.servers?.[0]?.url ?? '/api/integracao/v1', URL_SWAGGER_INTEGRACAO).href
  const urlEvento = (nome: string, metodo = rotaWebhook?.metodo ?? 'POST') => '?' + new URLSearchParams({ aba: 'webhooks', evento: nome, metodo })

  return <>
    <div className="api-docs-meta">
      <div><span>URL base</span><div><code>{urlBase}</code><Copiar valor={urlBase} legenda="Copiar URL base" /></div></div>
      <div><span><KeyRound size={14} aria-hidden="true" /> Autenticação da API de entrada</span><div><code>Authorization: Bearer SEU_TOKEN</code></div></div>
      <div><span>Versão da API</span><div><strong>{contrato.info.version}</strong></div></div>
    </div>
    <nav className="api-docs-modes" aria-label="Tipo de integração">
      <Link to={{ search: '?' + new URLSearchParams(rota ? { operacao: rota.operacao.operationId } : {}) }} onClick={() => setBusca('')} aria-current={!modoWebhook ? 'page' : undefined}>
        <ArrowDownLeft size={18} aria-hidden="true" /> API de entrada <span>{rotas.length}</span>
      </Link>
      <Link to={{ search: evento ? urlEvento(evento.nome) : '?aba=webhooks' }} onClick={() => setBusca('')} aria-current={modoWebhook ? 'page' : undefined}>
        <ArrowUpRight size={18} aria-hidden="true" /> Webhooks de saída <span>{eventos.length}</span>
      </Link>
    </nav>
    <div className="api-docs-explorer">
      <aside className="api-docs-index" aria-label={modoWebhook ? 'Lista de eventos' : 'Lista de rotas'}>
        <label className="api-docs-search">
          <Search size={17} aria-hidden="true" />
          <input type="search" value={busca} onChange={(e) => setBusca(e.target.value)} aria-label={modoWebhook ? 'Buscar evento' : 'Buscar rota'} placeholder={modoWebhook ? 'Buscar evento' : 'Buscar rota ou verbo HTTP'} />
        </label>
        <nav aria-label={modoWebhook ? 'Eventos documentados' : 'Rotas documentadas'}>
          {modoWebhook ? eventosFiltrados.map(({ nome }) => <Link key={nome} className="api-docs-index__event" to={{ search: urlEvento(nome) }} aria-current={evento?.nome === nome ? 'page' : undefined}>
            <ArrowUpRight size={15} aria-hidden="true" />
            <span><strong>{nomeEvento(nome)}</strong><code>{nome}</code></span>
          </Link>) : [...grupos].map((grupo) => <div key={grupo}>
            <h2>{grupo}</h2>
            {rotasFiltradas.filter(({ operacao }) => (operacao.tags?.[0] ?? 'Rotas') === grupo).map((item) => <Link key={item.operacao.operationId} to={{ search: '?' + new URLSearchParams({ operacao: item.operacao.operationId }) }} aria-current={rota?.operacao.operationId === item.operacao.operationId ? 'page' : undefined}>
              <Metodo metodo={item.metodo} />
              <span><strong>{item.operacao.summary}</strong><code>{item.caminho}</code></span>
            </Link>)}
          </div>)}
          {(modoWebhook ? eventosFiltrados.length : rotasFiltradas.length) === 0 && <p className="api-docs-index__empty" role="status">Nenhum {modoWebhook ? 'evento encontrado' : 'resultado encontrado'}.</p>}
        </nav>
      </aside>
      <article className="api-docs-detail">
        {modoWebhook ? (evento && rotaWebhook
          ? <EventoSaida key={evento.nome} contrato={contrato} evento={evento} rotas={rotasWebhook} rota={rotaWebhook} selecionarMetodo={(metodo) => urlEvento(evento.nome, metodo)} />
          : <p className="api-docs-note">Nenhum webhook documentado.</p>)
          : (rota ? <OperacaoEntrada key={rota.operacao.operationId} contrato={contrato} rota={rota} urlBase={urlBase} /> : <p className="api-docs-note">Nenhuma rota documentada.</p>)}
      </article>
    </div>
  </>
}

export default function DocumentacaoIntegracaoPage() {
  const contrato = useQuery({ queryKey: ['contrato-integracao'], queryFn: ({ signal }) => buscarContratoIntegracao(signal) })

  return <div className="page api-docs">
    <PageHeader title="Documentação da API" icon={BookOpen} highlight description="Consulte as rotas para integrar seu ERP e os eventos que o PonteWMS envia ao seu sistema.">
      <a className="api-docs-spec" href={URL_SWAGGER_INTEGRACAO} target="_blank" rel="noopener noreferrer">
        <FileJson size={17} aria-hidden="true" /> Swagger JSON <ArrowUpRight size={14} aria-hidden="true" />
      </a>
    </PageHeader>
    {contrato.isPending && <Spinner label="Carregando documentação da API…" />}
    {contrato.isError && <ErrorState message="Não foi possível carregar o contrato OpenAPI." onRetry={() => { void contrato.refetch() }} />}
    {contrato.data && <ExploradorIntegracao contrato={contrato.data} />}
  </div>
}
