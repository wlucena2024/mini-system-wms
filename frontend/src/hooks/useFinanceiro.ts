import { useQuery } from '@tanstack/react-query'
import { obterResumoFinanceiro } from '../api/financeiro'
import type { ResumoFinanceiroFiltro } from '../api/financeiro'
import type { ResumoFinanceiroResponse } from '../api/types'

/** Resumo financeiro (entradas e vendas em R$) do periodo informado. */
export function useResumoFinanceiro(
    filtro: ResumoFinanceiroFiltro = {},
    options: { enabled?: boolean } = {},
) {
    return useQuery<ResumoFinanceiroResponse>({
        queryKey: ['financeiro', 'resumo', filtro.inicio ?? null, filtro.fim ?? null],
        queryFn: () => obterResumoFinanceiro(filtro),
        enabled: options.enabled ?? true,
    })
}
