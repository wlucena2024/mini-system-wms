const segmentosReservados = new Set([
  'admin', 'api', 'q', 'assets', 'auth', 'login', 'coletor', 'alterar-senha', 'configuracoes', 'alertas', 'agenda-docas', 'portal-cliente',
  'cargas', 'catalogo', 'dashboard', 'demonstracao', 'enderecos', 'estoque', 'estrategias', 'expedicoes', 'fila-operacional',
  'financeiro', 'integracao', 'integracoes', 'inventarios', 'lotes', 'menu', 'movimentacoes', 'pedidos', 'produtos',
  'recebimentos', 'retornos', 'transferencias', 'unidades', 'usuarios',
])

export function normalizarSlug(valor: string): string {
  return valor.normalize('NFD').replace(/\p{M}+/gu, '').toLowerCase()
    .replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '')
}

export function slugDoCaminho(pathname: string): string | null {
  const segmento = pathname.split('/')[1] ?? ''
  return segmento.length <= 63 && /^[a-z0-9]+(?:-[a-z0-9]+)*$/.test(segmento) && !segmentosReservados.has(segmento)
    ? segmento : null
}

export const slugDaPagina = typeof window === 'undefined' ? null : slugDoCaminho(window.location.pathname)
export const urlDaUnidade = (slug: string, caminho: string) => '/' + slug + caminho
