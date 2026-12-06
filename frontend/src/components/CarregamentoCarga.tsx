import { useRef, useState, type FormEvent } from 'react'
import { createPortal } from 'react-dom'
import { Link } from 'react-router-dom'
import { useMutation } from '@tanstack/react-query'
import { Printer } from 'lucide-react'
import { post } from '../api/client'
import { exigirLeiturasResolvidas, postLeituraColetor } from '../api/leiturasColetor'
import { useAuth } from '../auth/AuthContext'
import { ROTA_COLETOR_CARREGAMENTO } from '../auth/permissoesTelas'
import { normalizarEtiqueta } from '../utils/etiqueta'
import { Button } from './Button'
import '../styles/cargas.css'

export interface Carregamento {
  cargaId: number
  conferenciaObrigatoria: boolean
  concluidoEm: string | null
  concluidoPor: string | null
  volumes: { codigo: string; pedido: string; lidoEm: string | null; lidoPor: string | null }[]
}
interface CargaDocumento { id: number; transportadora: string; rastreio: string | null; estado: string }
interface ExpedicaoDocumento { id: number; pedido: string; volumes: number }

export function CarregamentoCarga({ carga, expedicoes, dados, coletor, atualizar }: {
  carga: CargaDocumento; expedicoes: ExpedicaoDocumento[]; dados: Carregamento; coletor: boolean
  atualizar: (dados: Carregamento) => void
}) {
  const { usuario } = useAuth()
  const [codigo, setCodigo] = useState('')
  const input = useRef<HTMLInputElement>(null)
  const base = '/cargas/' + carga.id + '/carregamento'
  const lidos = dados.volumes.filter((v) => v.lidoEm).length
  const leitura = useMutation({
    networkMode: 'always',
    mutationFn: (etiqueta: string) => postLeituraColetor<Carregamento>(base + '/ler', { codigo: etiqueta },
      `Carregamento #${carga.id} · ${etiqueta}`),
    onSuccess: atualizar,
    onSettled: () => input.current?.focus(),
  })
  const concluir = useMutation({
    mutationFn: async () => {
      exigirLeiturasResolvidas()
      return post<Carregamento>(base + '/concluir')
    },
    onSuccess: atualizar,
  })
  const preparado = carga.estado === 'PREPARADA' && !dados.concluidoEm && dados.volumes.length > 0

  function ler(evento: FormEvent) {
    evento.preventDefault()
    if (leitura.isPending) return
    const etiqueta = normalizarEtiqueta(codigo)
    if (!etiqueta) return
    setCodigo('')
    leitura.mutate(etiqueta)
  }

  return <>
    <h3>Conferência de carregamento</h3>
    <p>{lidos} de {dados.volumes.length} volumes lidos
      {dados.concluidoPor && ' · Concluído por ' + dados.concluidoPor}</p>
    <div className="filters__actions">
      {!coletor && preparado && <Link className="btn btn--secondary" to={ROTA_COLETOR_CARREGAMENTO + '?carga=' + carga.id}>
        Abrir carregamento no coletor
      </Link>}
      <Button variant="secondary" iconLeft={<Printer size={16} />} onClick={() => window.print()}>Imprimir romaneio</Button>
    </div>
    {coletor && preparado && <>
      <form className="filters" onSubmit={ler}>
        <label className="field"><span className="field__label">Etiqueta do volume</span>
          <input required ref={input} autoFocus className="field__input" value={codigo} readOnly={leitura.isPending}
            autoComplete="off" maxLength={25} onChange={(e) => setCodigo(e.target.value)} />
        </label>
        <Button type="submit" loading={leitura.isPending}>Registrar leitura</Button>
      </form>
      <Button disabled={leitura.isPending || lidos !== dados.volumes.length} loading={concluir.isPending}
        onClick={() => concluir.mutate()}>Concluir carregamento</Button>
    </>}
    {(leitura.error ?? concluir.error) && <p role="alert" className="field-error">{(leitura.error ?? concluir.error)?.message}</p>}
    {dados.volumes.length > 0 && <ul>{dados.volumes.map((volume) => <li key={volume.codigo}>
      {volume.codigo} · Pedido {volume.pedido} · {volume.lidoEm ? 'Conferido' : 'Pendente'}
    </li>)}</ul>}
    {createPortal(<article className="romaneio-carga-print" aria-hidden="true">
      <h1>Romaneio de carga #{carga.id}</h1>
      {usuario?.armazemNome && <p>{usuario.armazemNome}</p>}
      <p>Transportadora · {carga.transportadora}</p>
      {carga.rastreio && <p>Rastreio · {carga.rastreio}</p>}
      <p>{expedicoes.length} expedições · {dados.volumes.length} volumes com etiqueta · {lidos} conferidos</p>
      {dados.concluidoEm && <p>Carregamento concluído em {new Date(dados.concluidoEm).toLocaleString('pt-BR')} por {dados.concluidoPor}</p>}
      <table className="table">
        <thead><tr><th>Pedido</th><th>Volumes</th><th>Etiquetas</th></tr></thead>
        <tbody>{expedicoes.map((expedicao) => <tr key={expedicao.id}>
          <td>{expedicao.pedido}</td><td>{expedicao.volumes}</td>
          <td>{dados.volumes.filter((v) => v.pedido === expedicao.pedido).map((v) => v.codigo).join(', ') || '—'}</td>
        </tr>)}</tbody>
      </table>
    </article>, document.body)}
  </>
}
