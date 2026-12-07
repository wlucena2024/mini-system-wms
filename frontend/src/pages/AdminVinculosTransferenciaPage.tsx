import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeftRight } from 'lucide-react'
import { useState } from 'react'
import { get, put } from '../api/client'
import { listarArmazens } from '../api/armazens'
import { Button } from '../components/Button'
import { PageHeader } from '../components/PageHeader'
import { TablePanel } from '../components/TablePanel'

interface Vinculo { origemId: number; origem: string; destinoId: number; destino: string; ativo: boolean }
const BASE = '/admin/transferencias/vinculos'

export function AdminVinculosTransferenciaPage() {
  const cache = useQueryClient()
  const [origemId, setOrigemId] = useState('')
  const [destinoId, setDestinoId] = useState('')
  const unidades = useQuery({ queryKey: ['admin', 'vinculos-unidades'], queryFn: () => listarArmazens('ATIVO') })
  const vinculos = useQuery({ queryKey: ['admin', 'vinculos-transferencia'], queryFn: () => get<Vinculo[]>(BASE) })
  const salvar = useMutation({
    mutationFn: (v: { origemId: number; destinoId: number; ativo: boolean }) => put<void>(BASE, v),
    onSuccess: () => cache.invalidateQueries({ queryKey: ['admin', 'vinculos-transferencia'] }),
  })
  const erro = unidades.error ?? vinculos.error ?? salvar.error
  const elegiveis = unidades.data?.filter((item) => !item.demonstracao) ?? []
  return (
    <section className="admin-page">
      <PageHeader title="Vínculos de transferência" icon={ArrowLeftRight}
        description="Defina de qual unidade a mercadoria pode sair e em qual pode ser recebida." highlight />
      {erro && <p role="alert" className="field-error">{erro.message}</p>}
      <form className="panel filters" onSubmit={(e) => {
        e.preventDefault()
        if (origemId && destinoId && origemId !== destinoId) {
          salvar.mutate({ origemId: Number(origemId), destinoId: Number(destinoId), ativo: true })
        }
      }}>
        {[
          { titulo: 'Origem', valor: origemId, restricao: destinoId, atualizar: setOrigemId },
          { titulo: 'Destino', valor: destinoId, restricao: origemId, atualizar: setDestinoId },
        ].map(({ titulo, valor, restricao, atualizar }) =>
          <label key={titulo} className="field"><span className="field__label">{titulo}</span>
            <select className="field__input" value={valor} onChange={(e) => atualizar(e.target.value)} required>
              <option value="">Selecione</option>
              {elegiveis.map((u) => <option key={u.id} value={u.id} disabled={String(u.id) === restricao}>{u.nomeFantasia ?? u.nome}</option>)}
            </select>
          </label>)}
        <Button type="submit" loading={salvar.isPending} disabled={!origemId || !destinoId}>Habilitar vínculo</Button>
      </form>
      <TablePanel title="Vínculos cadastrados" count={vinculos.data?.length ?? 0}>
        {vinculos.isPending && <p role="status">Carregando vínculos…</p>}
        {vinculos.data?.length === 0 && <p>Nenhum vínculo cadastrado.</p>}
        {!!vinculos.data?.length && <table className="table table--cards" role="table"><thead><tr><th>Origem</th><th>Destino</th><th>Situação</th><th>Ações</th></tr></thead>
          <tbody>{vinculos.data?.map((v) => <tr key={v.origemId + '-' + v.destinoId}>
            <td data-label="Origem">{v.origem}</td><td data-label="Destino">{v.destino}</td>
            <td data-label="Situação"><span className={v.ativo ? 'badge badge--success' : 'badge badge--neutral'}>{v.ativo ? 'Ativo' : 'Inativo'}</span></td>
            <td className="table__actions"><Button size="sm" variant="secondary" disabled={salvar.isPending}
              onClick={() => salvar.mutate({ origemId: v.origemId, destinoId: v.destinoId, ativo: !v.ativo })}>
              {v.ativo ? 'Desativar' : 'Reativar'}
            </Button></td>
          </tr>)}</tbody>
        </table>}
      </TablePanel>
    </section>
  )
}
