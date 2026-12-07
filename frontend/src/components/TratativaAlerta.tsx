import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type { AlertaOperacional, SituacaoTratativa } from '../api/alertas'
import { obterTratativa, salvarTratativa } from '../api/alertas'
import { formatarDataIso } from '../utils/semana'
import { Button } from './Button'
import { Modal } from './Modal'
import { Spinner } from './Spinner'

export const SITUAÇÕES_TRATATIVA = {
  PENDENTE: 'Pendente',
  EM_ANDAMENTO: 'Em andamento',
  ACAO_CONCLUIDA: 'Ação concluída',
} as const

export function TratativaAlerta({ alerta, fechar }: { alerta: AlertaOperacional; fechar: () => void }) {
  const cache = useQueryClient()
  const chave = ['alertas', 'tratativa', alerta.id]
  const consulta = useQuery({ queryKey: chave, queryFn: () => obterTratativa(alerta.id) })
  const salvar = useMutation({
    mutationFn: (registro: Parameters<typeof salvarTratativa>[1]) => salvarTratativa(alerta.id, registro),
    onSuccess: (dados) => {
      cache.setQueryData(chave, dados)
      void cache.invalidateQueries({ queryKey: ['alertas', 'fila'] })
    },
  })
  const dados = consulta.data
  const atual = dados?.historico[0]

  return <Modal open title="Tratativa do alerta" onClose={fechar} size="wide">
    <p><strong>{alerta.titulo}</strong> · {alerta.detalhe}</p>
    {consulta.isPending && <Spinner label="Carregando tratativa…" />}
    {consulta.error && <p role="alert" className="field-error">{consulta.error.message}</p>}
    {salvar.error && <p role="alert" className="field-error">{salvar.error.message}</p>}
    {dados?.podeAtualizar && (
      <form className="form" key={atual?.revisao ?? 0} onSubmit={(evento) => {
        evento.preventDefault()
        const campos = new FormData(evento.currentTarget)
        salvar.mutate({
          revisao: atual?.revisao ?? 0, responsavelId: Number(campos.get('responsavel') ?? atual?.responsavelId),
          proximaAcao: String(campos.get('acao')).trim(), prazo: String(campos.get('prazo') ?? atual?.prazo),
          situacao: campos.get('situacao') as SituacaoTratativa,
        })
      }}>
        {dados.podeAtribuir && <div className="filters">
          <label className="field"><span className="field__label">Responsável</span>
            <select name="responsavel" className="field__input" required
              defaultValue={dados.responsaveis.some(({ id }) => id === atual?.responsavelId) ? atual?.responsavelId : ''}>
              <option value="">Selecione</option>
              {dados.responsaveis.map(({ id, nome }) => <option key={id} value={id}>{nome}</option>)}
            </select>
          </label>
          <label className="field"><span className="field__label">Prazo</span>
            <input className="field__input" name="prazo" type="date" required defaultValue={atual?.prazo} />
          </label>
        </div>}
        <label className="field"><span className="field__label">Próxima ação ou andamento</span>
          <textarea className="field__input" name="acao" rows={3} required maxLength={500} defaultValue={atual?.proximaAcao} />
        </label>
        <label className="field"><span className="field__label">Situação da ação</span>
          <select className="field__input" name="situacao" defaultValue={atual?.situacao ?? 'PENDENTE'}>
            {(Object.entries(SITUAÇÕES_TRATATIVA)).map(([valor, rotulo]) => <option value={valor} key={valor}>{rotulo}</option>)}
          </select>
        </label>
        <Button type="submit" loading={salvar.isPending}>Salvar tratativa</Button>
      </form>
    )}
    {dados && <section className="form">
      <h3>Histórico da tratativa</h3>
      {dados.historico.length === 0 && <p>Aguardando atribuição pela supervisão.</p>}
      {dados.historico.map((registro) => (
        <article className="panel" key={registro.revisao}>
          <strong>{SITUAÇÕES_TRATATIVA[registro.situacao]} · {registro.responsavel}</strong>
          <p>{registro.proximaAcao}</p>
          <small>Prazo {formatarDataIso(registro.prazo)} · {registro.registradaPor} · {new Date(registro.registradaEm).toLocaleString('pt-BR')}</small>
        </article>
      ))}
    </section>}
  </Modal>
}
