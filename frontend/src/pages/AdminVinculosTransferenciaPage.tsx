import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeftRight } from 'lucide-react'
import { get, put } from '../api/client'
import { listarArmazens } from '../api/armazens'
import { Button } from '../components/Button'
import { PageHeader } from '../components/PageHeader'
import { TablePanel } from '../components/TablePanel'

interface Vinculo { origemId: number; origem: string; destinoId: number; destino: string; ativo: boolean }
const BASE = '/admin/transferencias/vinculos'

export function AdminVinculosTransferenciaPage() {
  const cache = useQueryClient()
  const unidades = useQuery({ queryKey: ['admin', 'vinculos-unidades'], queryFn: () => listarArmazens('ATIVO') })
  const vinculos = useQuery({ queryKey: ['admin', 'vinculos-transferencia'], queryFn: () => get<Vinculo[]>(BASE) })
  const salvar = useMutation({
    mutationFn: (v: { origemId: number; destinoId: number; ativo: boolean }) => put<void>(BASE, v),
    onSuccess: () => cache.invalidateQueries({ queryKey: ['admin', 'vinculos-transferencia'] }),
  })
  const erro = unidades.error ?? vinculos.error ?? salvar.error
  return (
    <section className="page">
      <PageHeader title="Vínculos de transferência" icon={ArrowLeftRight}
        description="Autorize quais unidades podem enviar mercadoria umas às outras." />
      {erro && <p role="alert" className="field-error">{erro.message}</p>}
      <form className="panel filters" onSubmit={(e) => {
        e.preventDefault()
        const dados = new FormData(e.currentTarget)
        salvar.mutate({ origemId: Number(dados.get('origem')), destinoId: Number(dados.get('destino')), ativo: true })
      }}>
        {[{ campo: 'origem', titulo: 'Origem' }, { campo: 'destino', titulo: 'Destino' }].map(({ campo, titulo }) =>
          <label key={campo} className="field"><span className="field__label">{titulo}</span>
            <select className="field__input" name={campo} required>
              <option value="">Selecione</option>
              {unidades.data?.filter((u) => !u.demonstracao).map((u) => <option key={u.id} value={u.id}>{u.nomeFantasia ?? u.nome}</option>)}
            </select>
          </label>)}
        <Button type="submit" loading={salvar.isPending}>Habilitar vínculo</Button>
      </form>
      <TablePanel title="Vínculos cadastrados" count={vinculos.data?.length ?? 0}>
        <table className="table"><thead><tr><th>Origem</th><th>Destino</th><th>Situação</th><th>Ações</th></tr></thead>
          <tbody>{vinculos.data?.map((v) => <tr key={v.origemId + '-' + v.destinoId}>
            <td>{v.origem}</td><td>{v.destino}</td><td>{v.ativo ? 'Ativo' : 'Inativo'}</td>
            <td><Button size="sm" variant="secondary" disabled={salvar.isPending}
              onClick={() => salvar.mutate({ origemId: v.origemId, destinoId: v.destinoId, ativo: !v.ativo })}>
              {v.ativo ? 'Desativar' : 'Reativar'}
            </Button></td>
          </tr>)}</tbody>
        </table>
      </TablePanel>
    </section>
  )
}
