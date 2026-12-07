import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { CalendarDays } from 'lucide-react'
import { Link } from 'react-router-dom'
import { get, post, postIdempotente, put } from '../api/client'
import { useAuth } from '../auth/AuthContext'
import { podeAcessarRota } from '../auth/permissoesTelas'
import { Button } from '../components/Button'
import { ErrorState } from '../components/ErrorState'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { TablePanel } from '../components/TablePanel'
import { formatarDataIso } from '../utils/semana'

type Tipo = 'RECEBIMENTO' | 'CARGA'
type Estado = 'AGENDADO' | 'CHEGOU' | 'EM_OPERACAO' | 'SAIU' | 'CANCELADO'
interface Opcao { id: number; nome: string }
interface Cadastro {
  docaId: number; tipo: Tipo; referenciaId: number; inicio: string; fim: string; placa: string
}
interface Horario extends Cadastro {
  id: number; doca: string; referencia: string; estado: Estado; chegada: string | null
  operacao: string | null; saida: string | null; esperaMinutos: number | null
}
interface Agenda { dia: string; docas: Opcao[]; horarios: Horario[]; podeCadastrarDoca: boolean }
const BASE = '/agenda-docas'
const estados: Record<Estado, string> = {
  AGENDADO: 'Agendado', CHEGOU: 'Aguardando doca', EM_OPERACAO: 'Em operação', SAIU: 'Veículo saiu', CANCELADO: 'Cancelado',
}
const proximos = {
  AGENDADO: { estado: 'CHEGOU', rotulo: 'Registrar chegada' },
  CHEGOU: { estado: 'EM_OPERACAO', rotulo: 'Iniciar operação' },
  EM_OPERACAO: { estado: 'SAIU', rotulo: 'Registrar saída' },
} as const
const dataHora = (valor: string) => `${formatarDataIso(valor.slice(0, 10))} às ${valor.slice(11, 16)}`

export function AgendaDocasPage() {
  const [dia, setDia] = useState('')
  const [edicao, setEdicao] = useState<Horario | null>()
  const [tipo, setTipo] = useState<Tipo>('RECEBIMENTO')
  const [busca, setBusca] = useState('')
  const [cancelando, setCancelando] = useState<number | null>(null)
  const cache = useQueryClient()
  const { usuario } = useAuth()
  const agenda = useQuery({ queryKey: ['agenda-docas', dia], queryFn: () => get<Agenda>(BASE, { dia: dia || undefined }),
    refetchInterval: 30_000 })
  const referencias = useQuery({ queryKey: ['agenda-docas', 'referencias', tipo, busca], enabled: edicao !== undefined,
    queryFn: () => get<Opcao[]>(BASE + '/referencias', { tipo, busca }) })
  const atualizar = () => cache.invalidateQueries({ queryKey: ['agenda-docas'] })
  const doca = useMutation({ mutationFn: (nome: string) => post<Opcao>(BASE + '/docas', { nome }), onSuccess: atualizar })
  const agendar = useMutation({ mutationFn: (dados: Cadastro) => edicao
    ? put<number>(BASE + '/' + edicao.id, dados) : postIdempotente<number>(BASE, dados),
  onSuccess: (_, dados) => { setEdicao(undefined); setDia(dados.inicio.slice(0, 10)); return atualizar() } })
  const evento = useMutation({ mutationFn: ({ id, estado }: { id: number; estado: Estado }) =>
    put<void>(BASE + '/' + id + '/estado', { estado }),
  onSuccess: () => { setCancelando(null); return atualizar() } })
  const horarios = agenda.data?.horarios ?? []

  function abrir(horario: Horario | null) {
    setTipo(horario?.tipo ?? 'RECEBIMENTO')
    setBusca('')
    agendar.reset()
    setEdicao(horario)
  }

  return <section className="page">
    <PageHeader title="Agenda de docas e portaria" icon={CalendarDays} highlight
      description="Organize as janelas de recebimento e coleta e acompanhe os veículos na unidade.">
      <Button disabled={!agenda.data?.docas.length} onClick={() => abrir(null)}>Agendar janela</Button>
    </PageHeader>
    <div className="panel filters">
      <label className="field"><span className="field__label">Data da agenda</span>
        <input type="date" className="field__input" value={dia || agenda.data?.dia || ''} onChange={(e) => setDia(e.target.value)} />
      </label>
      {agenda.data?.podeCadastrarDoca && <form className="filters" onSubmit={(e) => {
        e.preventDefault()
        const form = e.currentTarget
        doca.mutate(String(new FormData(form).get('nome')), { onSuccess: () => form.reset() })
      }}>
        <label className="field"><span className="field__label">Nome da nova doca</span>
          <input className="field__input" name="nome" required maxLength={60} />
        </label>
        <Button type="submit" variant="secondary" loading={doca.isPending}>Cadastrar doca</Button>
      </form>}
    </div>
    {agenda.error && <ErrorState message={agenda.error.message} onRetry={() => void agenda.refetch()} />}
    {(doca.error || evento.error) && <p role="alert" className="field-error">{(doca.error ?? evento.error)?.message}</p>}
    {agenda.isPending && <p role="status">Carregando agenda…</p>}
    {agenda.data?.docas.length === 0 && <p className="panel">Cadastre uma doca para começar a agendar.</p>}
    {agenda.data && <div className="stat-grid">
      {(['AGENDADO', 'CHEGOU', 'EM_OPERACAO', 'SAIU'] as const).map((estado) => <article className="stat-card" key={estado}>
        <span className="stat-card__label">{estados[estado]}</span>
        <strong className="stat-card__value">{horarios.filter((h) => h.estado === estado).length}</strong>
      </article>)}
    </div>}
    <TablePanel title="Janelas de atendimento" count={horarios.length}>
      {horarios.length === 0 && <p>Nenhuma janela para o dia selecionado.</p>}
      {horarios.length > 0 && <table className="table table--cards" role="table">
        <thead><tr><th>Horário</th><th>Doca e veículo</th><th>Documento</th><th>Situação</th><th>Ações</th></tr></thead>
        <tbody>{horarios.map((h) => {
          const rota = h.tipo === 'CARGA' ? '/cargas' : '/recebimentos/previsoes'
          const proximo = h.estado in proximos ? proximos[h.estado as keyof typeof proximos] : null
          return <tr key={h.id}>
            <td data-label="Horário">{dataHora(h.inicio)}<span className="cell-sub">Até {dataHora(h.fim)}</span></td>
            <td data-label="Doca e veículo" className="table__identity">{h.doca}<span className="cell-sub">{h.placa || 'Placa a definir'}</span></td>
            <td data-label="Documento">{podeAcessarRota(usuario, rota)
              ? <Link to={rota + (h.tipo === 'CARGA' ? '?carga=' : '?id=') + h.referenciaId}>{h.referencia}</Link>
              : h.referencia}</td>
            <td data-label="Situação"><strong>{estados[h.estado]}</strong>
              {h.esperaMinutos !== null && <span className="cell-sub">{h.esperaMinutos} min de espera</span>}
              {h.saida && <span className="cell-sub">Saída às {h.saida.slice(11, 16)}</span>}
            </td>
            <td className="table__actions">
              {proximo && <Button size="sm" onClick={() => evento.mutate({ id: h.id, estado: proximo.estado })} disabled={evento.isPending}>{proximo.rotulo}</Button>}
              {h.estado === 'AGENDADO' && <Button size="sm" variant="secondary" onClick={() => abrir(h)}>Reagendar</Button>}
              {(h.estado === 'AGENDADO' || h.estado === 'CHEGOU') && <Button size="sm" variant="ghost" onClick={() => {
                evento.reset(); setCancelando(h.id)
              }}>Cancelar janela</Button>}
            </td>
          </tr>
        })}</tbody>
      </table>}
    </TablePanel>
    <Modal open={edicao !== undefined} title={edicao ? 'Reagendar janela' : 'Agendar janela'} onClose={() => setEdicao(undefined)}>
      {edicao !== undefined && <form className="form" onSubmit={(e) => {
        e.preventDefault()
        const dados = new FormData(e.currentTarget)
        agendar.mutate({ docaId: Number(dados.get('doca')), tipo, referenciaId: Number(dados.get('referencia')),
          inicio: String(dados.get('inicio')), fim: String(dados.get('fim')), placa: String(dados.get('placa')) })
      }}>
        <label className="field"><span className="field__label">Tipo de operação</span>
          <select className="field__input" value={tipo} onChange={(e) => { setTipo(e.target.value as Tipo); setBusca('') }}>
            <option value="RECEBIMENTO">Recebimento previsto</option><option value="CARGA">Coleta de carga</option>
          </select>
        </label>
        <label className="field"><span className="field__label">Buscar documento</span>
          <input className="field__input" type="search" maxLength={120} value={busca} onChange={(e) => setBusca(e.target.value)} />
        </label>
        <label className="field"><span className="field__label">Documento</span>
          <select className="field__input" key={tipo} name="referencia" required defaultValue={edicao?.tipo === tipo ? edicao.referenciaId : ''}>
            <option value="">Selecione</option>
            {edicao?.tipo === tipo && !referencias.data?.some((opcao) => opcao.id === edicao.referenciaId) &&
              <option value={edicao.referenciaId}>{edicao.referencia}</option>}
            {referencias.data?.map((opcao) => <option key={opcao.id} value={opcao.id}>{opcao.nome}</option>)}
          </select>
        </label>
        <div className="filters">
          <label className="field"><span className="field__label">Doca</span>
            <select className="field__input" name="doca" required defaultValue={edicao?.docaId ?? ''}>
              <option value="">Selecione</option>
              {agenda.data?.docas.map((item) => <option key={item.id} value={item.id}>{item.nome}</option>)}
            </select>
          </label>
          <label className="field"><span className="field__label">Placa</span>
            <input className="field__input" name="placa" maxLength={12} defaultValue={edicao?.placa || ''} />
          </label>
          <label className="field"><span className="field__label">Início</span>
            <input className="field__input" type="datetime-local" name="inicio" required defaultValue={edicao?.inicio.slice(0, 16) ?? `${agenda.data?.dia}T08:00`} />
          </label>
          <label className="field"><span className="field__label">Fim</span>
            <input className="field__input" type="datetime-local" name="fim" required defaultValue={edicao?.fim.slice(0, 16) ?? `${agenda.data?.dia}T09:00`} />
          </label>
        </div>
        {(agendar.error || referencias.error) && <p role="alert" className="field-error">{(agendar.error ?? referencias.error)?.message}</p>}
        <Button type="submit" loading={agendar.isPending}>Salvar janela</Button>
      </form>}
    </Modal>
    <Modal open={cancelando !== null} title="Cancelar janela" onClose={() => setCancelando(null)}>
      <p>O horário volta a ficar disponível para outro veículo.</p>
      <Button loading={evento.isPending} onClick={() => {
        if (cancelando !== null) evento.mutate({ id: cancelando, estado: 'CANCELADO' })
      }}>Confirmar cancelamento</Button>
    </Modal>
  </section>
}
