import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { CalendarClock, PackagePlus, Truck } from 'lucide-react'
import { get } from '../api/client'
import { formatarDataIso } from '../utils/semana'
import { Button } from './Button'
import { TablePanel } from './TablePanel'

const etapas = [
  { id: 'CARGA', nome: 'Aguardando carga', icon: PackagePlus },
  { id: 'COLETA', nome: 'Aguardando coleta', icon: Truck },
  { id: 'ENTREGA', nome: 'Aguardando entrega', icon: CalendarClock },
] as const

type Etapa = typeof etapas[number]['id']
interface Registro {
  id: number
  referencia: string
  transportadora: string | null
  rastreio: string | null
  desde: string | null
  minutos: number | null
  prevista: string | null
  atrasada: boolean
  ocorrencia: string | null
}
interface Fila {
  totais: Record<Etapa, number>
  registros: Registro[]
  temMais: boolean
}

function espera(minutos: number | null) {
  if (minutos === null) return 'Sem data registrada'
  if (minutos === 0) return 'Menos de 1 min'
  if (minutos < 60) return `${minutos} min`
  const horas = Math.floor(minutos / 60)
  if (horas < 24) return `${horas} h`
  const dias = Math.floor(horas / 24)
  return `${dias} ${dias === 1 ? 'dia' : 'dias'}${horas % 24 ? ` e ${horas % 24} h` : ''}`
}

export function PendenciasTransporte({ abrirCarga, prepararExpedicao }: {
  abrirCarga: (id: number) => void
  prepararExpedicao: (id: number) => void
}) {
  const [etapa, setEtapa] = useState<Etapa>('CARGA')
  const [transportadora, setTransportadora] = useState('')
  const [pagina, setPagina] = useState(0)
  const fila = useQuery({
    queryKey: ['cargas', 'pendencias', etapa, transportadora, pagina],
    queryFn: () => get<Fila>('/cargas/pendencias', { etapa, transportadora, pagina }),
    refetchInterval: 30_000,
  })
  return (
    <section className="panel pendencias-transporte" aria-labelledby="pendencias-transporte">
      <div className="pendencias-transporte__topo">
        <div>
          <h2 id="pendencias-transporte" className="panel__title">Pendências de transporte</h2>
          <p className="field__hint">As pendências de cada etapa aparecem da mais antiga para a mais recente.</p>
        </div>
        <form className="pendencias-transporte__filtro" onSubmit={(evento) => {
          evento.preventDefault()
          setTransportadora(String(new FormData(evento.currentTarget).get('transportadora') ?? '').trim())
          setPagina(0)
        }}>
          <label className="field">
            <span className="field__label">Transportadora</span>
            <input type="search" className="field__input" name="transportadora" maxLength={120} />
          </label>
          <Button type="submit" variant="secondary">Filtrar</Button>
        </form>
      </div>
      <div className="pendencias-transporte__etapas" role="group" aria-label="Etapa do transporte">
        {etapas.map(({ id, nome, icon: Icon }) => (
          <button type="button" key={id} aria-pressed={etapa === id} className="stat-card pendencias-transporte__etapa"
            onClick={() => { setEtapa(id); setPagina(0) }}>
            <span className="stat-card__icon"><Icon size={19} aria-hidden="true" /></span>
            <span className="stat-card__label">{nome}</span>
            <strong className="stat-card__value">{fila.data?.totais[id] ?? '—'}</strong>
          </button>
        ))}
      </div>
      {fila.isPending && <p role="status">Carregando pendências…</p>}
      {fila.error && <p role="alert" className="field-error">{fila.error.message}</p>}
      {fila.data && (fila.data.registros.length === 0 ? <p>Nenhuma pendência nesta etapa e filtro.</p> :
        <TablePanel title={etapas.find(({ id }) => id === etapa)?.nome ?? ''}
          count={fila.data.totais[etapa]}>
          <table className="table table--cards" role="table">
            <thead><tr><th>Referência</th><th>Transportadora</th><th>Tempo na etapa</th><th>Prazo</th><th>Ação</th></tr></thead>
            <tbody>{fila.data.registros.map((registro) => (
              <tr key={registro.id}>
                <td data-label="Referência" className="table__identity">
                  <span className="table__identifier">{registro.referencia}</span>
                  {registro.rastreio && <span className="cell-sub">Rastreio · {registro.rastreio}</span>}
                  {registro.ocorrencia && <span className="cell-sub pendencias-transporte__ocorrencia">
                    Ocorrência · {registro.ocorrencia}
                  </span>}
                </td>
                <td data-label="Transportadora">{registro.transportadora || 'A definir'}</td>
                <td data-label="Tempo na etapa">
                  {espera(registro.minutos)}
                  {registro.desde && <span className="cell-sub">{formatarDataIso(registro.desde.slice(0, 10))}</span>}
                </td>
                <td data-label="Prazo">
                  {registro.prevista ? formatarDataIso(registro.prevista) : '—'}
                  {registro.atrasada && <span className="cell-sub pendencias-transporte__atraso">Atrasada</span>}
                </td>
                <td className="table__actions">
                  <Button size="sm" variant="secondary" className="table__action--main"
                    onClick={() => etapa === 'CARGA' ? prepararExpedicao(registro.id) : abrirCarga(registro.id)}>
                    {etapa === 'CARGA' ? 'Preparar carga' : 'Abrir carga'}
                  </Button>
                </td>
              </tr>
            ))}</tbody>
          </table>
        </TablePanel>)}
      {(pagina > 0 || fila.data?.temMais) && <div className="filters__actions">
        <Button variant="secondary" disabled={!pagina} onClick={() => setPagina(pagina - 1)}>Anterior</Button>
        <Button variant="secondary" disabled={!fila.data?.temMais} onClick={() => setPagina(pagina + 1)}>Próxima</Button>
      </div>}
    </section>
  )
}
