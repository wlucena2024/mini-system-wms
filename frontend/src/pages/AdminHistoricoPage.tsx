import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { listarHistoricoAdmin } from '../api/admin'
import { Button } from '../components/Button'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { Spinner } from '../components/Spinner'
import { useArmazens } from '../hooks/useArmazens'

const ROTULOS: Record<string, string> = {
  UNIDADE_CRIADA: 'Unidade cadastrada', UNIDADE_EDITADA: 'Cadastro alterado',
  UNIDADE_SUSPENSA: 'Unidade suspensa', UNIDADE_INATIVADA: 'Unidade inativada',
  UNIDADE_REATIVADA: 'Unidade reativada', UNIDADE_EXCLUIDA: 'Unidade excluída',
  SENHA_SUPERVISOR_REDEFINIDA: 'Senha do supervisor redefinida', OPERADOR_CRIADO: 'Operador cadastrado',
  OPERADOR_EDITADO: 'Cadastro do operador alterado', OPERADOR_BLOQUEADO: 'Operador inativado', OPERADOR_ATIVADO: 'Operador ativado',
  OPERADOR_SUSPENSO: 'Operador suspenso', DELEGACAO_ALTERADA: 'Permissão de gestão alterada',
  PERMISSOES_TELAS_ALTERADAS: 'Permissões de tela alteradas',
  FUNCOES_OPERACIONAIS_ALTERADAS: 'Funções operacionais alteradas',
  SENHA_OPERADOR_REDEFINIDA: 'Senha do operador redefinida',
}

const dataHora = new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short', timeStyle: 'medium' })

export function AdminHistoricoPage() {
  const [params, setParams] = useSearchParams()
  const filtro = Number(params.get('unidadeId'))
  const unidadeId = Number.isSafeInteger(filtro) && filtro > 0 ? filtro : undefined
  const unidades = useArmazens()
  return (
    <section className="admin-page">
      <header className="admin-hero">
        <div><h1>Histórico administrativo</h1><p>Consulte quem fez cada alteração e quando ela ocorreu.</p></div>
      </header>
      <section className="admin-directory" aria-label="Ações administrativas registradas">
        <div className="admin-directory__filters">
          <div className="field">
            <label className="field__label" htmlFor="historico-unidade">Unidade</label>
            <select className="field__input" id="historico-unidade" value={unidadeId ?? ''} onChange={(e) => {
              setParams(e.target.value ? { unidadeId: e.target.value } : {})
            }}>
              <option value="">Todas as unidades</option>
              {unidadeId && !unidades.data?.some((item) => item.id === unidadeId) && <option value={unidadeId}>Unidade #{unidadeId}</option>}
              {unidades.data?.map((unidade) => <option key={unidade.id} value={unidade.id}>{unidade.nome}</option>)}
            </select>
          </div>
        </div>
        <ListaHistorico key={unidadeId ?? 'todas'} unidadeId={unidadeId} />
      </section>
    </section>
  )
}

function ListaHistorico({ unidadeId }: { unidadeId?: number }) {
  const [cursores, setCursores] = useState<number[]>([])
  const cursor = cursores[cursores.length - 1]
  const query = useQuery({ queryKey: ['admin', 'historico', unidadeId, cursor], queryFn: () => listarHistoricoAdmin(cursor, unidadeId), staleTime: 0 })
  if (query.isLoading) return <Spinner label="Carregando histórico..." />
  if (query.isError) return <ErrorState message="Não foi possível carregar o histórico." onRetry={() => query.refetch()} />
  const eventos = query.data?.eventos ?? []
  const ultimoEvento = eventos[eventos.length - 1]
  return (
    <>
      {eventos.length === 0 ? <EmptyState title="Nenhuma ação registrada" /> : (
        <div className="table-wrapper admin-directory__table">
          <table className="table admin-table">
            <thead><tr><th>Data e hora</th><th>Ação</th><th>Responsável</th><th>Unidade</th><th>Usuário afetado</th></tr></thead>
            <tbody>{eventos.map((evento) => (
              <tr key={evento.id}>
                <td data-label="Data e hora"><time dateTime={evento.ocorridoEm}>{dataHora.format(new Date(evento.ocorridoEm))}</time></td>
                <td data-label="Ação"><strong>{ROTULOS[evento.acao] ?? evento.acao}</strong></td>
                <td data-label="Responsável">{evento.administradorNome}<span className="cell-sub">{evento.administradorLogin}</span></td>
                <td data-label="Unidade">{evento.armazemNome}</td>
                <td data-label="Usuário afetado">{evento.usuarioLogin ?? '—'}</td>
              </tr>
            ))}</tbody>
          </table>
        </div>
      )}
      {(cursores.length > 0 || query.data?.temProxima) && (
        <div className="admin-history-pagination">
          <Button variant="secondary" disabled={!cursores.length} onClick={() => setCursores(cursores.slice(0, -1))}>Anterior</Button>
          <Button variant="secondary" disabled={!query.data?.temProxima || !ultimoEvento}
            onClick={() => ultimoEvento && setCursores([...cursores, ultimoEvento.id])}>Próxima</Button>
        </div>
      )}
    </>
  )
}
