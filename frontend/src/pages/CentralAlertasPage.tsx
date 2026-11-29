import { PageHeader } from '../components/PageHeader'
import { BellRing, AlertTriangle, PackageCheck } from 'lucide-react'
import { useState } from 'react'
import { ApiError } from '../api/client'
import type { AlertaResponse } from '../api/types'
import { Button } from '../components/Button'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { Spinner } from '../components/Spinner'
import {
  useAlertas,
  useMarcarAlertaLido,
  useProdutosBaixoEstoque,
} from '../hooks/useAlertas'
import { useToast } from '../hooks/useToast'

/** Formata um LocalDateTime ISO para exibicao amigavel, com fallback ao valor cru. */
function formatarDataHora(valor: string): string {
  const data = new Date(valor)
  if (Number.isNaN(data.getTime())) {
    return valor
  }
  return data.toLocaleString('pt-BR')
}

export function CentralAlertasPage() {
  const { showToast } = useToast()

  const alertasQuery = useAlertas()
  const baixoEstoqueQuery = useProdutosBaixoEstoque()
  const marcarLido = useMarcarAlertaLido()
  const [marcandoId, setMarcandoId] = useState<number | null>(null)

  const totalAlertas = alertasQuery.data?.length ?? 0
  const totalBaixoEstoque = baixoEstoqueQuery.data?.length ?? 0

  async function handleMarcarLido(alerta: AlertaResponse) {
    setMarcandoId(alerta.id)
    try {
      await marcarLido.mutateAsync(alerta.id)
      showToast(`Alerta de ${alerta.produtoCodigo} marcado como lido.`, 'success')
    } catch (err) {
      if (err instanceof ApiError) {
        showToast(err.message, 'error')
      } else {
        showToast('Não foi possível marcar o alerta como lido.', 'error')
      }
    } finally {
      setMarcandoId(null)
    }
  }

  return (
    <section className="page">
      <PageHeader title="Central de Alertas" icon={BellRing} />

      {/* ---------- Resumo ---------- */}
      <div className="stat-grid">
        <div className={`stat-card${totalAlertas > 0 ? ' stat-card--alert' : ''}`}>
          <span className="stat-card__label">Alertas não lidos</span>
          {alertasQuery.isLoading && <Spinner label="Carregando..." />}
          {alertasQuery.isError && (
            <ErrorState
              message="Não foi possível carregar os alertas."
              onRetry={() => alertasQuery.refetch()}
            />
          )}
          {alertasQuery.isSuccess && <span className="stat-card__value">{totalAlertas}</span>}
        </div>

        <div className={`stat-card${totalBaixoEstoque > 0 ? ' stat-card--alert' : ''}`}>
          <span className="stat-card__label">Produtos com baixo estoque</span>
          {baixoEstoqueQuery.isLoading && <Spinner label="Carregando..." />}
          {baixoEstoqueQuery.isError && (
            <ErrorState
              message="Não foi possível carregar o baixo estoque."
              onRetry={() => baixoEstoqueQuery.refetch()}
            />
          )}
          {baixoEstoqueQuery.isSuccess && (
            <span className="stat-card__value">{totalBaixoEstoque}</span>
          )}
        </div>
      </div>

      {/* ---------- Alertas de estoque baixo (nao lidos) ---------- */}
      <section className="panel" aria-label="Alertas de estoque baixo">
        <h2 className="panel__title">
          <AlertTriangle size={18} aria-hidden="true" /> Alertas de estoque baixo
        </h2>

        {alertasQuery.isLoading && <Spinner label="Carregando alertas..." />}

        {alertasQuery.isError && (
          <ErrorState
            message="Não foi possível carregar os alertas."
            onRetry={() => alertasQuery.refetch()}
          />
        )}

        {alertasQuery.isSuccess && alertasQuery.data.length === 0 && (
          <EmptyState title="Nenhum alerta" message="Nenhum alerta de estoque baixo em aberto." />
        )}

        {alertasQuery.isSuccess && alertasQuery.data.length > 0 && (
          <div className="table-wrapper">
            <table className="table">
              <thead>
                <tr>
                  <th>Código</th>
                  <th>Produto</th>
                  <th className="table__num">Saldo no momento</th>
                  <th className="table__num">Estoque mínimo</th>
                  <th>Data/hora</th>
                  <th className="table__actions-col">Ações</th>
                </tr>
              </thead>
              <tbody>
                {alertasQuery.data.map((alerta) => (
                  <tr key={alerta.id} className="row--alert">
                    <td>{alerta.produtoCodigo}</td>
                    <td>
                      <PackageCheck size={14} aria-hidden="true" /> {alerta.produtoNome}
                    </td>
                    <td className="table__num">{alerta.saldoNoMomento}</td>
                    <td className="table__num">{alerta.estoqueMinimo}</td>
                    <td>{formatarDataHora(alerta.dataHora)}</td>
                    <td className="table__actions">
                      <Button
                        variant="secondary"
                        size="sm"
                        loading={marcarLido.isPending && marcandoId === alerta.id}
                        onClick={() => handleMarcarLido(alerta)}
                      >
                        {marcarLido.isPending && marcandoId === alerta.id
                          ? 'Marcando...'
                          : 'Marcar como lido'}
                      </Button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {/* ---------- Produtos atualmente com baixo estoque ---------- */}
      <section className="panel" aria-label="Produtos com baixo estoque">
        <h2 className="panel__title">Produtos atualmente com baixo estoque</h2>

        {baixoEstoqueQuery.isLoading && <Spinner label="Carregando produtos..." />}

        {baixoEstoqueQuery.isError && (
          <ErrorState
            message="Não foi possível carregar os produtos com baixo estoque."
            onRetry={() => baixoEstoqueQuery.refetch()}
          />
        )}

        {baixoEstoqueQuery.isSuccess && baixoEstoqueQuery.data.length === 0 && (
          <EmptyState
            title="Estoque em dia"
            message="Nenhum produto no limite ou abaixo do estoque mínimo."
          />
        )}

        {baixoEstoqueQuery.isSuccess && baixoEstoqueQuery.data.length > 0 && (
          <div className="table-wrapper">
            <table className="table">
              <thead>
                <tr>
                  <th>Código</th>
                  <th>Produto</th>
                  <th className="table__num">Saldo físico</th>
                  <th className="table__num">Reservado</th>
                  <th className="table__num">Disponível</th>
                  <th className="table__num">Estoque mínimo</th>
                </tr>
              </thead>
              <tbody>
                {baixoEstoqueQuery.data.map((produto) => (
                  <tr key={produto.produtoId} className="row--alert">
                    <td>{produto.codigo}</td>
                    <td>{produto.nome}</td>
                    <td className="table__num">{produto.saldoFisico}</td>
                    <td className="table__num">{produto.saldoReservado}</td>
                    <td className="table__num">{produto.saldoDisponivel}</td>
                    <td className="table__num">{produto.estoqueMinimo}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </section>
  )
}
