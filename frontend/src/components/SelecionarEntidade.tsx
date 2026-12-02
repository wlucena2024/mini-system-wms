import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { listarOpcoesEntidade, PAPEIS_ENTIDADE } from '../api/dadosMestres'
import type { PapelEntidade, OpcaoEntidade } from '../api/dadosMestres'
import { Button } from './Button'

interface Props {
  papel: PapelEntidade
  selecionada?: number
  nome: string
  onChange: (entidade?: OpcaoEntidade) => void
}

export function SelecionarEntidade({ papel, selecionada, nome, onChange }: Props) {
  const [busca, setBusca] = useState('')
  const [pagina, setPagina] = useState(0)
  const [aberto, setAberto] = useState(false)
  const consulta = useQuery({
    queryKey: ['dados-mestres', 'opcoes', papel, busca, pagina],
    enabled: aberto,
    queryFn: () => listarOpcoesEntidade(papel, busca, pagina),
  })
  const rotulo = PAPEIS_ENTIDADE[papel].singular.toLowerCase()
  return (
    <div className="field">
      <Button variant="secondary" size="sm" type="button" aria-expanded={aberto} onClick={() => setAberto(!aberto)}>
        {selecionada ? 'Trocar ' : 'Selecionar '}{rotulo} do cadastro
      </Button>
      {aberto && <>
        <label className="field">
          <span className="field__label">Buscar {rotulo}</span>
          <input className="field__input" type="search" value={busca}
            onChange={(e) => { setBusca(e.target.value); setPagina(0) }} />
        </label>
        <label className="field">
          <span className="field__label">Cadastro vinculado</span>
          <select className="field__input" value={selecionada ?? ''} onChange={(e) => {
            onChange(consulta.data?.find((opcao) => String(opcao.id) === e.target.value))
            setAberto(false)
          }}>
            <option value="">{consulta.isLoading ? 'Carregando…' : 'Sem vínculo com o cadastro'}</option>
            {selecionada && !consulta.data?.some((opcao) => opcao.id === selecionada) &&
              <option value={selecionada}>{nome}</option>}
            {consulta.data?.map((opcao) => <option key={opcao.id} value={opcao.id}>{opcao.nome}</option>)}
          </select>
        </label>
        {consulta.isError && <p className="field-error" role="alert">{consulta.error.message}</p>}
        {(pagina > 0 || consulta.data?.length === 50) && <div className="filters__actions">
          <Button type="button" variant="secondary" size="sm" disabled={!pagina || consulta.isFetching}
            onClick={() => setPagina(pagina - 1)}>Anterior</Button>
          <Button type="button" variant="secondary" size="sm" disabled={consulta.data?.length !== 50 || consulta.isFetching}
            onClick={() => setPagina(pagina + 1)}>Próxima</Button>
        </div>}
      </>}
    </div>
  )
}
