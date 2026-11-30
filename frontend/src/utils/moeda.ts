/** Formata um valor em reais (R$ 1.234,50). */
export function formatarMoeda(valor: number | null | undefined): string {
    return new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' }).format(
        Number(valor ?? 0),
    )
}

const moedaUnitario = new Intl.NumberFormat('pt-BR', {
    style: 'currency',
    currency: 'BRL',
    maximumFractionDigits: 6,
})

export function formatarCustoUnitario(valor: number | null | undefined): string {
    return valor == null ? 'Sem custo' : moedaUnitario.format(valor)
}

/** Formato compacto para eixos de gráfico (1,2 mil). */
export function formatarMoedaCompacta(valor: number): string {
    return new Intl.NumberFormat('pt-BR', { notation: 'compact', maximumFractionDigits: 1 }).format(
        valor,
    )
}

/**
 * Converte o texto digitado em número. Aceita vírgula ou ponto como separador
 * decimal. Retorna null quando vazio ou inválido.
 */
export function paraNumero(texto: string): number | null {
    const limpo = texto.trim().replace(',', '.')
    if (limpo === '') {
        return null
    }
    const numero = Number(limpo)
    return Number.isFinite(numero) ? numero : null
}
