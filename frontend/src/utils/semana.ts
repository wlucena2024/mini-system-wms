/**
 * Utilitários da "janela de semana" do Dashboard.
 *
 * A estratégia de Pedido guarda quantos dias da semana o Dashboard exibe por
 * padrão, sempre contados a partir da segunda-feira:
 *   7 -> segunda a domingo | 5 -> segunda a sexta | 1 -> somente segunda.
 */

const NOMES_DIAS = ['segunda', 'terça', 'quarta', 'quinta', 'sexta', 'sábado', 'domingo'] as const

export const DIAS_SEMANA_PADRAO = 7

/** Garante um inteiro entre 1 e 7 (valor inválido/ausente vira 7). */
export function normalizarDias(dias: number | null | undefined): number {
  const n = Math.trunc(Number(dias))
  if (!Number.isFinite(n) || n < 1) {
    return DIAS_SEMANA_PADRAO
  }
  return Math.min(n, 7)
}

/** Formata uma data local como YYYY-MM-DD (sem passar por UTC, que deslocaria o dia). */
function paraIso(data: Date): string {
  const ano = data.getFullYear()
  const mes = String(data.getMonth() + 1).padStart(2, '0')
  const dia = String(data.getDate()).padStart(2, '0')
  return `${ano}-${mes}-${dia}`
}

/**
 * Retorna o período (YYYY-MM-DD) da semana corrente: da segunda-feira até o
 * N-ésimo dia da semana. A semana vai de segunda a domingo, então o domingo
 * pertence à semana que termina nele.
 */
export function periodoDaSemana(
  dias: number | null | undefined,
  referencia: Date = new Date(),
): { inicio: string; fim: string } {
  const n = normalizarDias(dias)
  const hoje = new Date(referencia.getFullYear(), referencia.getMonth(), referencia.getDate())
  // getDay(): 0 = domingo ... 6 = sábado. Desloca para 0 = segunda ... 6 = domingo.
  const deslocamento = (hoje.getDay() + 6) % 7
  const segunda = new Date(hoje)
  segunda.setDate(hoje.getDate() - deslocamento)
  const ultimo = new Date(segunda)
  ultimo.setDate(segunda.getDate() + n - 1)
  return { inicio: paraIso(segunda), fim: paraIso(ultimo) }
}

/** Texto amigável da janela: "segunda a domingo", "segunda a sexta"... */
export function descreverJanela(dias: number | null | undefined): string {
  const n = normalizarDias(dias)
  if (n === 1) {
    return 'somente segunda'
  }
  return `${NOMES_DIAS[0]} a ${NOMES_DIAS[n - 1]}`
}

/** "2026-10-26" -> "26/10/2026". */
export function formatarDataIso(iso: string): string {
  const [ano, mes, dia] = iso.split('-')
  if (!ano || !mes || !dia) {
    return iso
  }
  return `${dia}/${mes}/${ano}`
}
