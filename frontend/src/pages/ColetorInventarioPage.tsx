import { useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ClipboardCheck } from 'lucide-react'
import { ciclosKey, listarCiclosColetor, registrarContagemCega, type TarefaCiclo } from '../api/ciclosInventario'
import { Button } from '../components/Button'
import { ErrorState } from '../components/ErrorState'
import { PageHeader } from '../components/PageHeader'
import { useToast } from '../hooks/useToast'

export function ColetorInventarioPage() {
  const cache = useQueryClient()
  const { showToast } = useToast()
  const [pagina, setPagina] = useState(0)
  const [selecionada, setSelecionada] = useState<TarefaCiclo | null>(null)
  const [quantidade, setQuantidade] = useState('')
  const tarefas = useQuery({ queryKey: [...ciclosKey, 'coletor', pagina], queryFn: () => listarCiclosColetor(pagina) })
  const salvar = useMutation({
    mutationFn: (dados: { tarefa: TarefaCiclo; quantidade: number }) => registrarContagemCega(dados.tarefa, dados.quantidade),
    onSuccess: () => {
      setSelecionada(null)
      setQuantidade('')
      showToast('Contagem registrada.', 'success')
      void cache.invalidateQueries({ queryKey: ciclosKey })
      void cache.invalidateQueries({ queryKey: ['inventarios'] })
    },
  })

  function enviar(evento: FormEvent<HTMLFormElement>) {
    evento.preventDefault()
    if (selecionada && quantidade !== '') salvar.mutate({ tarefa: selecionada, quantidade: Number(quantidade) })
  }

  return <section className="page">
    <PageHeader title="Inventário no coletor" icon={ClipboardCheck} />
    {tarefas.isLoading && <p role="status">Carregando tarefas…</p>}
    {tarefas.error && <ErrorState message={tarefas.error.message} onRetry={() => tarefas.refetch()} />}
    {selecionada ? <form className="panel" onSubmit={enviar}>
      <h2>{selecionada.situacao === 'RECONTAGEM' ? 'Segunda contagem' : 'Primeira contagem'}</h2>
      <p><strong>{selecionada.sku} · {selecionada.produto}</strong></p>
      <p>{selecionada.endereco ?? (selecionada.lote ? 'Sem endereço' : 'Produto inteiro')}
        {selecionada.lote && ' · Lote ' + selecionada.lote}</p>
      <label className="field">
        <span className="field__label">Quantidade física na unidade base</span>
        <input className="field__input" type="number" inputMode="numeric" min={0} max={2147483647} step={1}
          required value={quantidade} onChange={(evento) => setQuantidade(evento.target.value)} />
      </label>
      {salvar.error && <p role="alert" className="field-error">{salvar.error.message}</p>}
      <div className="filters__actions">
        <Button type="submit" disabled={salvar.isPending}>Registrar contagem</Button>
        <Button variant="secondary" disabled={salvar.isPending} onClick={() => setSelecionada(null)}>Voltar</Button>
      </div>
    </form> : <>
      {tarefas.data?.length === 0 && <p>Nenhuma tarefa disponível nesta página.</p>}
      <div className="coletor-portal__cartoes">
        {tarefas.data?.map((tarefa) => <Button key={tarefa.id} variant="secondary" onClick={() => {
          salvar.reset()
          setQuantidade('')
          setSelecionada(tarefa)
        }}>
          {tarefa.situacao === 'RECONTAGEM' ? 'Recontar' : 'Contar'} {tarefa.sku} · {tarefa.lote ?? tarefa.endereco ?? 'Produto inteiro'}
        </Button>)}
      </div>
      {(pagina > 0 || tarefas.data?.length === 50) && <div className="filters__actions">
        <Button variant="secondary" disabled={!pagina || tarefas.isFetching} onClick={() => setPagina(pagina - 1)}>Anterior</Button>
        <Button variant="secondary" disabled={tarefas.data?.length !== 50 || tarefas.isFetching} onClick={() => setPagina(pagina + 1)}>Próxima</Button>
      </div>}
    </>}
  </section>
}
