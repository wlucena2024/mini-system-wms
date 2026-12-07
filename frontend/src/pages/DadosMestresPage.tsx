import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Plus, Users } from 'lucide-react'
import { listarEntidades, PAPEIS_ENTIDADE, salvarEntidade } from '../api/dadosMestres'
import type { CadastroEntidade, Entidade, PapelEntidade } from '../api/dadosMestres'
import { useAuth } from '../auth/AuthContext'
import { AcessoPortalCliente } from '../components/AcessoPortalCliente'
import { Button } from '../components/Button'
import { ErrorState } from '../components/ErrorState'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { TablePanel } from '../components/TablePanel'

const papeis = Object.keys(PAPEIS_ENTIDADE) as PapelEntidade[]
const campos = [
  { id: 'nome', label: 'Nome ou razão social', max: 120 },
  { id: 'documento', label: 'CPF ou CNPJ', max: 24 },
  { id: 'email', label: 'E-mail', max: 160 },
  { id: 'telefone', label: 'Telefone', max: 40 },
  { id: 'endereco', label: 'Endereço', max: 255 },
] as const

export function DadosMestresPage({ papel }: { papel: PapelEntidade }) {
  const categoria = PAPEIS_ENTIDADE[papel]
  const cache = useQueryClient()
  const { usuario } = useAuth()
  const [portal, setPortal] = useState<Entidade | null>(null)
  const [busca, setBusca] = useState('')
  const [pagina, setPagina] = useState(0)
  const [form, setForm] = useState<CadastroEntidade | null>(null)
  const [id, setId] = useState<number>()
  const lista = useQuery({
    queryKey: ['dados-mestres', papel, busca, pagina],
    queryFn: () => listarEntidades(papel, busca, pagina),
  })
  const salvar = useMutation({
    mutationFn: (dados: CadastroEntidade) => salvarEntidade(dados, id),
    onSuccess: async () => {
      setForm(null)
      await cache.invalidateQueries({ queryKey: ['dados-mestres'] })
    },
  })

  function abrir(entidade?: Entidade) {
    salvar.reset()
    setId(entidade?.id)
    if (entidade) {
      const { nome, documento, papeis, email, telefone, endereco, ativo } = entidade
      setForm({ nome, documento, papeis, email, telefone, endereco, ativo })
    } else {
      setForm({ nome: '', documento: null, papeis: [papel], email: null, telefone: null, endereco: null, ativo: true })
    }
  }

  return (
    <section className="page">
      <PageHeader title={categoria.plural} icon={Users}>
        <Button iconLeft={<Plus size={16} />} onClick={() => abrir()}>Cadastrar {categoria.singular.toLowerCase()}</Button>
      </PageHeader>
      <div className="panel filters">
        <label className="field">
          <span className="field__label">Buscar por nome ou documento</span>
          <input className="field__input" type="search" value={busca}
            onChange={(e) => { setBusca(e.target.value); setPagina(0) }} />
        </label>
      </div>
      <TablePanel title="Cadastros" count={lista.data?.length ?? 0}>
        {lista.isLoading && <p role="status">Carregando cadastros…</p>}
        {lista.isError && <ErrorState message={lista.error.message} onRetry={() => lista.refetch()} />}
        {lista.data?.length === 0 && <p>Nenhum resultado nesta página.</p>}
        {Boolean(lista.data?.length) && <table className="table">
          <thead><tr><th>Nome</th><th>CPF ou CNPJ</th><th>Contato</th><th>Papéis</th><th>Situação</th><th>Ações</th></tr></thead>
          <tbody>{lista.data?.map((e) => <tr key={e.id}>
            <td>{e.nome}{e.endereco && <span className="cell-sub">{e.endereco}</span>}</td>
            <td>{e.documento ?? '—'}</td><td>{e.email ?? '—'}{e.telefone && <span className="cell-sub">{e.telefone}</span>}</td>
            <td>{e.papeis.map((p) => PAPEIS_ENTIDADE[p].singular).join(', ')}</td><td>{e.ativo ? 'Ativo' : 'Inativo'}</td>
            <td className="table__actions">
              <Button variant="secondary" size="sm" onClick={() => abrir(e)}>Editar<span className="sr-only"> {e.nome}</span></Button>
              {papel === 'CLIENTE' && e.ativo && usuario?.perfil === 'SUPERVISOR' &&
                <Button variant="secondary" size="sm" onClick={() => setPortal(e)}>Acesso ao portal<span className="sr-only"> {e.nome}</span></Button>}
            </td>
          </tr>)}</tbody>
        </table>}
      </TablePanel>
      {portal && <AcessoPortalCliente cliente={portal} fechar={() => setPortal(null)} />}
      {(pagina > 0 || lista.data?.length === 50) && <div className="filters__actions">
        <Button variant="secondary" disabled={!pagina || lista.isFetching} onClick={() => setPagina(pagina - 1)}>Anterior</Button>
        <span>Página {pagina + 1}</span>
        <Button variant="secondary" disabled={lista.data?.length !== 50 || lista.isFetching}
          onClick={() => setPagina(pagina + 1)}>Próxima</Button>
      </div>}
      {form && <Modal open title={(id ? 'Editar ' : 'Cadastrar ') + categoria.singular.toLowerCase()}
        onClose={() => { if (!salvar.isPending) setForm(null) }}>
        <form className="form" onSubmit={(e) => { e.preventDefault(); salvar.mutate(form) }}>
          {campos.map((campo) => <label className="field" key={campo.id}>
            <span className="field__label">{campo.label}</span>
            <input className="field__input" required={campo.id === 'nome'} maxLength={campo.max}
              type={campo.id === 'email' ? 'email' : campo.id === 'telefone' ? 'tel' : 'text'}
              value={form[campo.id] ?? ''} onChange={(e) => setForm({ ...form, [campo.id]: e.target.value })} />
          </label>)}
          <fieldset className="form-section">
            <legend className="form-section__title">Papéis</legend>
            <div className="filters__actions">{papeis.map((p) => <label key={p}>
              <input type="checkbox" checked={form.papeis.includes(p)} onChange={(e) => setForm({ ...form,
                papeis: e.target.checked ? [...form.papeis, p] : form.papeis.filter((atual) => atual !== p),
              })} />{' '}{PAPEIS_ENTIDADE[p].singular}
            </label>)}</div>
          </fieldset>
          <label><input type="checkbox" checked={form.ativo}
            onChange={(e) => setForm({ ...form, ativo: e.target.checked })} /> Disponível para novos documentos</label>
          {salvar.isError && <p role="alert" className="field-error">{salvar.error.message}</p>}
          <Button type="submit" loading={salvar.isPending} disabled={!form.nome.trim() || form.papeis.length === 0}>Salvar</Button>
        </form>
      </Modal>}
    </section>
  )
}
