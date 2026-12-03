import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { get } from '../api/client'
import { Button } from './Button'

interface SaldoParaSelecao {
  saldoId: number
  lote: string
  validade: string
  endereco: string | null
  quantidade: number
  reservado: number
  bloqueado: boolean
}

interface Props {
  produtoId: number
  value: string
  onChange: (value: string) => void
  modo: 'contagem' | 'avaria' | 'transferencia'
}

export function SelecionarSaldoLote({ produtoId, value, onChange, modo }: Props) {
  const [pagina, setPagina] = useState(0)
  const contagem = modo === 'contagem'
  const hoje = new Intl.DateTimeFormat('sv-SE', { timeZone: 'America/Sao_Paulo' }).format(new Date())
  const consulta = useQuery({
    queryKey: ['lotes', 'selecao', produtoId, pagina, contagem],
    queryFn: () => get<SaldoParaSelecao[]>('/lotes', { produtoId, pagina, incluirZerados: contagem }),
  })
  const opcoes = consulta.data?.filter((s) => contagem ||
    (s.quantidade > s.reservado && (modo !== 'transferencia' || (s.validade >= hoje && !s.bloqueado))))

  function paginar(indice: number) {
    onChange('')
    setPagina(indice)
  }

  return (
    <div className="field">
      <label className="field">
        <span className="field__label">Lote e posição</span>
        <select className="field__input" required value={value} onChange={(e) => onChange(e.target.value)}>
          <option value="">{consulta.isLoading ? 'Carregando lotes…' : opcoes?.length ? 'Selecione o lote' : 'Nenhum lote nesta página'}</option>
          {opcoes?.map((saldo) => <option key={saldo.saldoId} value={saldo.saldoId}>
            {saldo.lote} · {saldo.endereco ?? 'Sem endereço'} · {saldo.validade.split('-').reverse().join('/')} · {
              contagem ? saldo.quantidade + ' no físico' : saldo.quantidade - saldo.reservado + ' livres'}
          </option>)}
        </select>
      </label>
      {consulta.isError && <p role="alert" className="field-error">{consulta.error.message}</p>}
      {(pagina > 0 || consulta.data?.length === 50) && <div className="filters__actions">
        <Button type="button" variant="secondary" size="sm" disabled={!pagina || consulta.isFetching}
          onClick={() => paginar(pagina - 1)}>Lotes anteriores</Button>
        <Button type="button" variant="secondary" size="sm" disabled={consulta.data?.length !== 50 || consulta.isFetching}
          onClick={() => paginar(pagina + 1)}>Próximos lotes</Button>
      </div>}
    </div>
  )
}
