import { lerSessao } from '../auth/authStorage'
import { ApiError, postIdempotente } from './client'

export const EVENTO_LEITURA_COLETOR = 'pontewms:leitura-coletor'

interface Leitura {
  chave: string
  rota: string
  dados: unknown
  rotulo: string
  criadaEm: number
  erro?: string
}

interface EstadoLeituras {
  pendente?: Leitura
  confirmada?: string
}

const ROTAS = [
  /^\/recebimentos\/\d+\/coletor\/conferir$/,
  /^\/expedicoes\/(?:coletor\/(?:separacao|expedicao)|checkout|ondas)\/\d+\/ler$/,
  /^\/enderecos\/(?:armazenagem\/\d+\/concluir|reposicao-interna\/\d+\/repor)$/,
  /^\/cargas\/\d+\/carregamento\/ler$/,
]

const chaveDoUsuario = () => {
  const usuario = lerSessao('armazem')?.usuario
  return usuario?.armazemId == null ? null : 'pontewms:leituras:' + usuario.armazemId + ':' + usuario.id
}

function ler(chave: string): EstadoLeituras {
  try {
    const prefixo = chave + ':pendente:'
    const leituras: Leitura[] = []
    for (let indice = 0; indice < localStorage.length; indice += 1) {
      const nome = localStorage.key(indice)
      if (!nome?.startsWith(prefixo)) continue
      const leitura = JSON.parse(localStorage.getItem(nome) ?? 'null') as Leitura | null
      if (leitura && ROTAS.some((rota) => rota.test(leitura.rota))) leituras.push(leitura)
    }
    leituras.sort((a, b) => a.criadaEm - b.criadaEm || a.chave.localeCompare(b.chave))
    return { pendente: leituras[0], confirmada: localStorage.getItem(chave) ?? undefined }
  } catch {
    return {}
  }
}

const notificar = () => window.dispatchEvent(new Event(EVENTO_LEITURA_COLETOR))

function salvar(chave: string, leitura: Leitura) {
  localStorage.setItem(chave + ':pendente:' + leitura.chave, JSON.stringify(leitura))
  notificar()
}

function remover(chave: string, leitura: Leitura) {
  localStorage.removeItem(chave + ':pendente:' + leitura.chave)
}

function confirmar(chave: string, leitura: Leitura) {
  remover(chave, leitura)
  try { localStorage.setItem(chave, leitura.rotulo) } catch { /* A leitura já foi confirmada pelo servidor. */ }
  notificar()
}

export function estadoLeituras(): EstadoLeituras {
  const chave = chaveDoUsuario()
  return chave ? ler(chave) : {}
}

export function exigirLeiturasResolvidas() {
  if (estadoLeituras().pendente) throw new Error('Resolva a leitura pendente no coletor antes de continuar.')
}

let enviando = false

async function comExclusividade<T>(chave: string, acao: () => Promise<T>): Promise<T> {
  if (navigator.locks) return navigator.locks.request(chave, acao)
  if (enviando) throw new Error('Aguarde o envio anterior.')
  enviando = true
  try {
    return await acao()
  } finally {
    enviando = false
  }
}

async function enviar<T>(chave: string, leitura: Leitura, reenvio: boolean): Promise<T> {
  if (chaveDoUsuario() !== chave) throw new Error('Entre na unidade da leitura pendente.')
  if (!navigator.onLine) throw new Error('Leitura guardada. Reconecte o coletor para enviar.')
  const controlador = new AbortController()
  const prazo = window.setTimeout(() => controlador.abort(), 8000)
  try {
    const resposta = await postIdempotente<T>(leitura.rota, leitura.dados, leitura.chave, controlador.signal)
    confirmar(chave, leitura)
    return resposta
  } catch (erro) {
    if (erro instanceof ApiError && erro.status < 500 && ![401, 408, 429].includes(erro.status)) {
      if (reenvio) salvar(chave, { ...leitura, erro: erro.message })
      else {
        remover(chave, leitura)
        notificar()
      }
      throw erro
    }
    throw new Error('A leitura está guardada. Reenvie quando a conexão voltar.')
  } finally {
    window.clearTimeout(prazo)
  }
}

export async function postLeituraColetor<T>(rota: string, dados: unknown, rotulo: string): Promise<T> {
  const chave = chaveDoUsuario()
  if (!chave || !ROTAS.some((permitida) => permitida.test(rota))) throw new Error('Leitura indisponível nesta sessão.')
  return comExclusividade(chave, async () => {
    if (chaveDoUsuario() !== chave) throw new Error('A sessão do coletor mudou.')
    exigirLeiturasResolvidas()
    const leitura = { rota, dados, rotulo, chave: crypto.randomUUID(), criadaEm: Date.now() }
    try {
      salvar(chave, leitura)
    } catch {
      throw new Error('O navegador não conseguiu guardar a leitura. Libere espaço no armazenamento do coletor.')
    }
    return enviar<T>(chave, leitura, false)
  })
}

export async function reenviarLeitura(): Promise<boolean> {
  const chave = chaveDoUsuario()
  if (!chave) return false
  return comExclusividade(chave, async () => {
    const leitura = ler(chave).pendente
    if (!leitura || leitura.erro) return false
    await enviar(chave, leitura, true)
    return true
  })
}

export async function descartarLeituraRejeitada() {
  const chave = chaveDoUsuario()
  if (!chave) return
  await comExclusividade(chave, async () => {
    if (chaveDoUsuario() !== chave) return
    const pendente = ler(chave).pendente
    if (pendente?.erro) {
      remover(chave, pendente)
      notificar()
    }
  })
}
