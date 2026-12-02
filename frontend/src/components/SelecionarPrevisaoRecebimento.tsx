import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { listarPrevisoes, previsaoDisponivel, previsoesKey } from '../api/previsoesRecebimento'
import type { PrevisaoRecebimento } from '../api/previsoesRecebimento'
import { Button } from './Button'

interface Props {
  selecionada?: number
  onChange: (previsao?: PrevisaoRecebimento) => void
}

export function SelecionarPrevisaoRecebimento({ selecionada, onChange }: Props) {
  const [aberto, setAberto] = useState(false)
  const [busca, setBusca] = useState('')
  const [pagina, setPagina] = useState(0)
  const consulta = useQuery({ queryKey: [...previsoesKey, 'vinculo', busca, pagina], enabled: aberto,
    queryFn: () => listarPrevisoes(busca, pagina) })
  const opcoes = consulta.data?.filter(previsaoDisponivel)

  return <div className="field">
    <Button variant="secondary" size="sm" aria-expanded={aberto} onClick={() => setAberto(!aberto)}>
      {selecionada ? 'Previsão #' + selecionada + ' vinculada' : 'Vincular recebimento previsto'}
    </Button>
    {aberto && <>
      <label className="field"><span className="field__label">Buscar previsão</span>
        <input className="field__input" type="search" value={busca}
          onChange={(e) => { setBusca(e.target.value); setPagina(0) }} />
      </label>
      <label className="field"><span className="field__label">Previsão da nota</span>
        <select className="field__input" value={selecionada ?? ''} onChange={(e) => {
          onChange(opcoes?.find((p) => String(p.id) === e.target.value))
          setAberto(false)
        }}>
          <option value="">{consulta.isLoading ? 'Carregando previsões…' : 'Sem previsão vinculada'}</option>
          {selecionada && !opcoes?.some((p) => p.id === selecionada) && <option value={selecionada}>Previsão #{selecionada}</option>}
          {opcoes?.map((p) => <option value={p.id} key={p.id}>{p.referencia} · {p.fornecedor}</option>)}
        </select>
      </label>
      {consulta.error && <p role="alert" className="field-error">{consulta.error.message}</p>}
      {consulta.data && opcoes?.length === 0 && <p className="field__hint">Nenhuma previsão disponível nesta página.</p>}
      {(pagina > 0 || consulta.data?.length === 50) && <div className="filters__actions">
        <Button variant="secondary" size="sm" disabled={!pagina || consulta.isFetching} onClick={() => setPagina(pagina - 1)}>Anterior</Button>
        <Button variant="secondary" size="sm" disabled={consulta.data?.length !== 50 || consulta.isFetching}
          onClick={() => setPagina(pagina + 1)}>Próxima</Button>
      </div>}
    </>}
  </div>
}
