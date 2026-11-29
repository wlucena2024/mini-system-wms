import type { TipoDocumento } from '../api/authTypes'

export const UFS = [
  'AC', 'AL', 'AP', 'AM', 'BA', 'CE', 'DF', 'ES', 'GO', 'MA', 'MT', 'MS', 'MG', 'PA',
  'PB', 'PR', 'PE', 'PI', 'RJ', 'RN', 'RS', 'RO', 'RR', 'SC', 'SP', 'SE', 'TO',
] as const

export function apenasDigitos(valor: string): string {
  return valor.replace(/\D/g, '')
}

/** 000.000.000-00 (aplicada enquanto o usuario digita). */
export function mascararCpf(valor: string): string {
  const d = apenasDigitos(valor).slice(0, 11)
  const [a, b, c, e] = [d.slice(0, 3), d.slice(3, 6), d.slice(6, 9), d.slice(9, 11)]
  return a + (b ? `.${b}` : '') + (c ? `.${c}` : '') + (e ? `-${e}` : '')
}

/** 00.000.000/0000-00 (aplicada enquanto o usuario digita). */
export function mascararCnpj(valor: string): string {
  const d = apenasDigitos(valor).slice(0, 14)
  const [a, b, c, e, f] = [
    d.slice(0, 2),
    d.slice(2, 5),
    d.slice(5, 8),
    d.slice(8, 12),
    d.slice(12, 14),
  ]
  return a + (b ? `.${b}` : '') + (c ? `.${c}` : '') + (e ? `/${e}` : '') + (f ? `-${f}` : '')
}

/** 00000-000. */
export function mascararCep(valor: string): string {
  const d = apenasDigitos(valor).slice(0, 8)
  return d.length > 5 ? `${d.slice(0, 5)}-${d.slice(5)}` : d
}

export function mascararDocumento(tipo: TipoDocumento, valor: string): string {
  return tipo === 'CPF' ? mascararCpf(valor) : mascararCnpj(valor)
}

function todosIguais(digitos: string): boolean {
  return new Set(digitos).size === 1
}

export function cpfValido(valor: string): boolean {
  const cpf = apenasDigitos(valor)
  if (cpf.length !== 11 || todosIguais(cpf)) {
    return false
  }
  const digito = (base: string): number => {
    let soma = 0
    for (let i = 0; i < base.length; i++) {
      soma += Number(base[i]) * (base.length + 1 - i)
    }
    const resto = (soma * 10) % 11
    return resto === 10 ? 0 : resto
  }
  const d1 = digito(cpf.slice(0, 9))
  const d2 = digito(cpf.slice(0, 9) + d1)
  return Number(cpf[9]) === d1 && Number(cpf[10]) === d2
}

const PESOS_CNPJ_1 = [5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2]
const PESOS_CNPJ_2 = [6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2]

export function cnpjValido(valor: string): boolean {
  const cnpj = apenasDigitos(valor)
  if (cnpj.length !== 14 || todosIguais(cnpj)) {
    return false
  }
  const digito = (base: string, pesos: number[]): number => {
    let soma = 0
    for (let i = 0; i < base.length; i++) {
      soma += Number(base[i]) * pesos[i]
    }
    const resto = soma % 11
    return resto < 2 ? 0 : 11 - resto
  }
  const d1 = digito(cnpj.slice(0, 12), PESOS_CNPJ_1)
  const d2 = digito(cnpj.slice(0, 12) + d1, PESOS_CNPJ_2)
  return Number(cnpj[12]) === d1 && Number(cnpj[13]) === d2
}

export function documentoValido(tipo: TipoDocumento, valor: string): boolean {
  return tipo === 'CPF' ? cpfValido(valor) : cnpjValido(valor)
}
