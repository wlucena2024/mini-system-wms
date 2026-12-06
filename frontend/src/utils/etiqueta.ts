export function normalizarEtiqueta(codigo: string) {
  return codigo.trim().toUpperCase().replace(/^\]A[0-9]/, '').replace(/^\*|\*$/g, '')
}
