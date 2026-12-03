import { useId, useRef, useState } from 'react'
import type { ComponentPropsWithoutRef } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Search } from 'lucide-react'
import { listarOpcoesEntidade, PAPEIS_ENTIDADE } from '../api/dadosMestres'
import type { PapelEntidade, OpcaoEntidade } from '../api/dadosMestres'
import { Button } from './Button'
import { FieldError } from './FieldError'
import '../styles/selecionar-entidade.css'

interface Props {
  papel: PapelEntidade
  selecionada?: number
  nome: string
  onChange: (entidade?: OpcaoEntidade) => void
  manual?: Omit<ComponentPropsWithoutRef<'input'>, 'value' | 'className'>
  erroManual?: string
}

export function SelecionarEntidade({ papel, selecionada, nome, onChange, manual, erroManual }: Props) {
  const id = useId()
  const botao = useRef<HTMLButtonElement>(null)
  const [busca, setBusca] = useState('')
  const [pagina, setPagina] = useState(0)
  const [aberto, setAberto] = useState(false)
  const podeBuscar = !manual?.readOnly && !manual?.disabled
  const consulta = useQuery({
    queryKey: ['dados-mestres', 'opcoes', papel, busca, pagina],
    enabled: aberto && podeBuscar,
    queryFn: () => listarOpcoesEntidade(papel, busca, pagina),
  })
  const rotulo = PAPEIS_ENTIDADE[papel].singular
  const inputId = manual?.id ?? id
  const erroId = inputId + '-error'

  function abrirBusca() {
    setBusca('')
    setPagina(0)
    setAberto(!aberto)
  }

  return (
    <div className="field entidade-picker">
      <div className="entidade-picker__cabecalho">
        {manual ? <label className="field__label" htmlFor={inputId}>{rotulo}</label>
          : <span className="field__label">{rotulo}</span>}
        {podeBuscar && <Button variant="secondary" size="sm" type="button" ref={botao} aria-expanded={aberto} aria-controls={aberto ? id + '-opcoes' : undefined}
          aria-label={(selecionada ? 'Trocar ' : 'Buscar ') + rotulo.toLowerCase() + ' no cadastro'}
          iconLeft={<Search size={14} aria-hidden="true" />} onClick={abrirBusca}>
          {selecionada ? 'Trocar cadastro' : 'Buscar cadastro'}
        </Button>}
      </div>
      {manual && <>
        <input {...manual} id={inputId} className="field__input" value={nome}
          aria-invalid={Boolean(erroManual)} aria-describedby={erroManual ? erroId : undefined} />
        <FieldError id={erroId} message={erroManual} />
      </>}
      {selecionada && <span className="field__hint">{manual ? 'Vinculado ao cadastro' : nome}</span>}
      {aberto && podeBuscar && <div id={id + '-opcoes'} className="entidade-picker__busca">
        <div className="entidade-picker__campos">
          <label>
            <span className="field__label">Buscar {rotulo.toLowerCase()}</span>
            <input className="field__input" type="search" value={busca} autoFocus
              onKeyDown={(e) => { if (e.key === 'Enter') e.preventDefault() }}
              onChange={(e) => { setBusca(e.target.value); setPagina(0) }} />
          </label>
          <label>
            <span className="field__label">Resultado do cadastro</span>
            <select className="field__input" value={selecionada ?? ''} onChange={(e) => {
              onChange(consulta.data?.find((opcao) => String(opcao.id) === e.target.value))
              setAberto(false)
              botao.current?.focus()
            }}>
              <option value="">{consulta.isLoading ? 'Carregando…' : selecionada ? 'Remover vínculo' : 'Selecione um cadastro'}</option>
              {selecionada && !consulta.data?.some((opcao) => opcao.id === selecionada) &&
                <option value={selecionada}>{nome}</option>}
              {consulta.data?.map((opcao) => <option key={opcao.id} value={opcao.id}>{opcao.nome}</option>)}
            </select>
          </label>
        </div>
        {consulta.isError && <p className="field-error" role="alert">{consulta.error.message}</p>}
        {consulta.data?.length === 0 && <span className="field__hint" role="status">Nenhum cadastro encontrado.</span>}
        {(pagina > 0 || consulta.data?.length === 50) && <div className="filters__actions">
          <Button type="button" variant="secondary" size="sm" disabled={!pagina || consulta.isFetching}
            onClick={() => setPagina(pagina - 1)}>Anterior</Button>
          <Button type="button" variant="secondary" size="sm" disabled={consulta.data?.length !== 50 || consulta.isFetching}
            onClick={() => setPagina(pagina + 1)}>Próxima</Button>
        </div>}
      </div>}
    </div>
  )
}
