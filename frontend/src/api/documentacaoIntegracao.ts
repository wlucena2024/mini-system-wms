import { buildUrl } from './client'

type Referencia = { $ref: string }
type Item<T> = T | Referencia

export interface EsquemaApi {
  type?: string | string[]
  format?: string
  const?: string
  items?: Item<EsquemaApi>
  properties?: Record<string, Item<EsquemaApi>>
  oneOf?: EsquemaApi[]
}

interface Conteudo {
  schema?: Item<EsquemaApi>
  example?: unknown
}

export interface ParametroApi {
  name: string
  in: string
  required?: boolean
  description?: string
  schema?: Item<EsquemaApi>
}

interface Resposta {
  description: string
  content?: Record<string, Conteudo>
}

interface Corpo {
  required?: boolean
  content: Record<string, Conteudo>
}

interface Operacao {
  operationId: string
  tags?: string[]
  summary: string
  description?: string
  'x-pontewms-escopo'?: string
  parameters?: Item<ParametroApi>[]
  requestBody?: Item<Corpo>
  responses: Record<string, Item<Resposta>>
  security?: Record<string, string[]>[]
}

const METODOS_HTTP = ['get', 'post', 'put', 'patch', 'delete', 'head', 'options', 'trace'] as const
type MetodoHttp = typeof METODOS_HTTP[number]
interface Servidor { url: string; description?: string }
type Caminho = Partial<Record<MetodoHttp, Operacao>> & { servers?: Servidor[] }

export interface ContratoIntegracao {
  openapi: string
  info: { version: string }
  paths: Record<string, Caminho>
  servers?: Servidor[]
  webhooks?: Record<string, Caminho>
  components: {
    schemas: Record<string, EsquemaApi>
    securitySchemes?: Record<string, { scheme: string; description?: string }>
  }
}

export interface RotaDocumentada {
  caminho: string
  metodo: Uppercase<MetodoHttp>
  operacao: Operacao
}

export const URL_SWAGGER_INTEGRACAO = buildUrl('/integracao/v1/swagger.json')

export async function buscarContratoIntegracao(signal: AbortSignal): Promise<ContratoIntegracao> {
  const resposta = await fetch(URL_SWAGGER_INTEGRACAO, { signal, headers: { Accept: 'application/json' } })
  if (!resposta.ok) throw new Error('Não foi possível carregar o contrato da API.')
  const contrato = await resposta.json()
  if (!contrato?.openapi || !contrato.info?.version || !contrato.paths || !contrato.components?.schemas) {
    throw new Error('O servidor retornou um contrato OpenAPI inválido.')
  }
  return contrato
}

export function listarRotasDocumentadas(caminhos: Record<string, Caminho>): RotaDocumentada[] {
  return Object.entries(caminhos).flatMap(([caminho, definicao]) => METODOS_HTTP.flatMap((metodo) => {
    const operacao = definicao[metodo]
    return operacao ? [{ caminho, metodo: metodo.toUpperCase() as Uppercase<MetodoHttp>, operacao }] : []
  }))
}

export function resolverReferencia<T>(contrato: ContratoIntegracao, item: Item<T> | undefined): T | undefined {
  if (!item || typeof item !== 'object' || !('$ref' in item)) return item as T | undefined
  if (typeof item.$ref !== 'string' || !item.$ref.startsWith('#/')) return

  return item.$ref.slice(2).split('/').reduce<unknown>((valor, segmento) => {
    const chave = segmento.replace(/~1/g, '/').replace(/~0/g, '~')
    if (valor && typeof valor === 'object' && Object.prototype.hasOwnProperty.call(valor, chave)) {
      return (valor as Record<string, unknown>)[chave]
    }
  }, contrato) as T | undefined
}

export function expandirEsquema(contrato: ContratoIntegracao, esquema: unknown, visitados: string[] = []): unknown {
  if (Array.isArray(esquema)) return esquema.map((item) => expandirEsquema(contrato, item, visitados))
  if (!esquema || typeof esquema !== 'object') return esquema
  if ('$ref' in esquema && typeof esquema.$ref === 'string' && !visitados.includes(esquema.$ref)) {
    const resolvido = resolverReferencia(contrato, { $ref: esquema.$ref })
    if (resolvido) return expandirEsquema(contrato, resolvido, [...visitados, esquema.$ref])
  }
  return Object.fromEntries(Object.entries(esquema).map(([chave, valor]) => [chave, expandirEsquema(contrato, valor, visitados)]))
}

export function tipoEsquema(esquema: Item<EsquemaApi> | undefined): string | undefined {
  if (!esquema) return
  if ('$ref' in esquema) return esquema.$ref.split('/').pop()
  if (esquema.format) return esquema.format
  if (esquema.type === 'array') return `${tipoEsquema(esquema.items) ?? 'item'}[]`
  return Array.isArray(esquema.type) ? esquema.type.join(' | ') : esquema.type
}

export function listarEventosDocumentados(contrato: ContratoIntegracao) {
  const envelope = contrato.components.schemas.EventoSaida
  return (envelope?.oneOf ?? []).flatMap(({ properties }) => {
    const discriminador = properties?.evento
    if (!discriminador || !('const' in discriminador) || !discriminador.const) return []
    return [{
      nome: discriminador.const,
      esquema: {
        ...envelope,
        properties: { ...envelope.properties, ...properties },
        oneOf: undefined,
      },
    }]
  })
}

export function exemploCurl(urlBase: string, rota: RotaDocumentada, parametros: ParametroApi[], corpo?: Corpo) {
  const json = corpo?.content['application/json']
  const corpoExemplo = corpo?.required ? json?.example : undefined
  const caminho = rota.caminho.replace(/\{([^}]+)\}/g, (_, nome: string) => `SEU_${nome.toUpperCase()}`)
  const query = new URLSearchParams(parametros.flatMap((parametro) => parametro.in === 'query' && parametro.required
    ? [[parametro.name, `SEU_${parametro.name.toUpperCase()}`]]
    : [])).toString()
  const url = urlBase.replace(/\/$/, '') + caminho + (query ? `?${query}` : '')
  const aspas = (valor: string) => "'" + valor.replace(/'/g, "'\"'\"'") + "'"
  return [
    `curl --request ${rota.metodo} ${aspas(url)}`,
    "  --header 'Authorization: Bearer SEU_TOKEN'",
    "  --header 'Accept: application/json'",
    ...parametros.filter((parametro) => parametro.in === 'header' && parametro.required)
      .map(({ name }) => `  --header ${aspas(`${name}: ${name === 'Idempotency-Key' ? 'SUA_UUID' : 'SEU_VALOR'}`)}`),
    ...(corpoExemplo === undefined ? [] : [
      "  --header 'Content-Type: application/json'",
      `  --data ${aspas(JSON.stringify(corpoExemplo, null, 2))}`,
    ]),
  ].join(' \\' + '\n')
}
