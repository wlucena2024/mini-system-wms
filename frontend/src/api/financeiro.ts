import { get } from './client'
import type { ResumoFinanceiroResponse } from './types'

const BASE = '/financeiro'

export interface ResumoFinanceiroFiltro {
    inicio?: string
    fim?: string
}

export function obterResumoFinanceiro(
    filtro: ResumoFinanceiroFiltro = {},
): Promise<ResumoFinanceiroResponse> {
    return get<ResumoFinanceiroResponse>(`${BASE}/resumo`, {
        inicio: filtro.inicio,
        fim: filtro.fim,
    })
}
