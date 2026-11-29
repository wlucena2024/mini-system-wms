export const INDICADORES_GTIN14 = [1, 2, 3, 4, 5, 6, 7, 8] as const

function digitoVerificador(corpo: string): number {
  let soma = 0
  let peso = 3
  for (let posicao = corpo.length - 1; posicao >= 0; posicao--) {
    soma += Number(corpo[posicao]) * peso
    peso = 4 - peso
  }
  return (10 - soma % 10) % 10
}

export function gerarGtin14(gtinBase: string, indicador: number): string | null {
  const informado = gtinBase.trim()
  const base = informado.length === 14 && informado.startsWith('0') ? informado.slice(1) : informado
  if (!/^(?:[0-9]{8}|[0-9]{12,13})$/.test(base)
      || !INDICADORES_GTIN14.some((valor) => valor === indicador)) {
    return null
  }

  const corpoBase = base.slice(0, -1)
  if (Number(base[base.length - 1]) !== digitoVerificador(corpoBase)) return null

  const corpoEmbalagem = String(indicador) + corpoBase.padStart(12, '0')
  return corpoEmbalagem + digitoVerificador(corpoEmbalagem)
}

export function primeiroIndicadorLivre(gtinBase: string, codigosOcupados: ReadonlySet<string>): number | null {
  for (const indicador of INDICADORES_GTIN14) {
    const codigo = gerarGtin14(gtinBase, indicador)
    if (codigo && !codigosOcupados.has(codigo)) return indicador
  }
  return null
}
