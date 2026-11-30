import { ROTA_LOGIN_COLETOR } from './permissoesTelas'

export function destinoOperacional(state: unknown, padrao = '/'): string {
  const origem = typeof state === 'object' && state !== null && 'from' in state ? state.from : null
  if (typeof origem !== 'string' || !origem.startsWith('/') || origem.startsWith('//')
      || origem.includes('\\') || /[\u0000-\u0020]/.test(origem)) {
    return padrao
  }

  const caminho = origem.split(/[?#]/)[0].replace(/\/+$/, '') || '/'
  if (caminho.startsWith('/admin') || caminho === '/login' || caminho === ROTA_LOGIN_COLETOR
      || caminho === '/alterar-senha') return padrao
  return origem
}
