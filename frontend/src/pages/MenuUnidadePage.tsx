import { useState } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { ArrowDown, ArrowUp, KeyRound, ListTree, Plus, Trash2 } from 'lucide-react'
import { ApiError } from '../api/client'
import { autorizarMenu, chaveMenu, salvarMenu } from '../api/menu'
import type { AutorizacaoMenu, PreferenciasMenu } from '../api/menu'
import { useAuth } from '../auth/AuthContext'
import { normalizarSlug } from '../auth/rotaUnidade'
import { Button } from '../components/Button'
import { PageHeader } from '../components/PageHeader'
import { CATALOGO_MENU } from '../components/Sidebar'

const padrao: PreferenciasMenu = { grupos: [], atalhos: ['/alertas'], ocultas: [] }

function mover<T>(lista: T[], indice: number, direcao: number) {
  const resultado = [...lista]
  const destino = indice + direcao
  if (destino >= 0 && destino < resultado.length) {
    const item = resultado[indice]
    resultado[indice] = resultado[destino]
    resultado[destino] = item
  }
  return resultado
}

const nomes = new Map(CATALOGO_MENU.map((tela) => [tela.to, tela.label]))

export function MenuUnidadePage() {
  const { usuario } = useAuth()
  const cache = useQueryClient()
  const [acesso, setAcesso] = useState<AutorizacaoMenu | null>(null)
  const [preferencias, setPreferencias] = useState<PreferenciasMenu>(padrao)
  const [filtro, setFiltro] = useState('')
  const [novoGrupo, setNovoGrupo] = useState('')
  const [mensagem, setMensagem] = useState('')
  const [autorizando, setAutorizando] = useState(false)

  async function desbloquear(senha: string) {
    setAutorizando(true)
    setMensagem('')
    try {
      const dados = await autorizarMenu(senha)
      setAcesso(dados)
      setPreferencias(dados.configuracao.versao ? dados.configuracao.preferencias : padrao)
    } catch (erro) {
      setMensagem(erro instanceof ApiError && erro.status === 403
        ? 'Não foi possível confirmar a senha. Verifique a senha atual e tente novamente.'
        : erro instanceof Error ? erro.message : 'Não foi possível abrir o editor.')
    } finally {
      setAutorizando(false)
    }
  }

  const salvar = useMutation({
    mutationFn: ({ autorizacao, mudancas }: { autorizacao: AutorizacaoMenu; mudancas: PreferenciasMenu }) =>
      salvarMenu(autorizacao.codigo, autorizacao.configuracao.versao, mudancas),
    onSuccess: (dados) => {
      cache.setQueryData(chaveMenu(usuario?.armazemId), dados)
      setAcesso((anterior) => anterior && ({ ...anterior, configuracao: dados }))
      setMensagem('Menu da unidade atualizado.')
    },
    onError: (erro) => {
      if (erro instanceof ApiError && (erro.status === 403 || erro.status === 409)) setAcesso(null)
      setMensagem(erro.message)
    },
  })
  const busca = normalizarSlug(filtro)
  const telas = CATALOGO_MENU.filter((tela) => normalizarSlug(tela.label).includes(busca))

  function mudarGrupo(rota: string, destino: number) {
    setPreferencias((atual) => ({ ...atual, grupos: atual.grupos.map((grupo, indice) => ({
      ...grupo, rotas: [...grupo.rotas.filter((item) => item !== rota), ...(destino === indice ? [rota] : [])],
    })) }))
  }

  function alterarVisibilidade(rota: string, visivel: boolean) {
    setPreferencias((atual) => ({ ...atual, ocultas: visivel
      ? atual.ocultas.filter((item) => item !== rota) : [...atual.ocultas, rota],
    atalhos: visivel ? atual.atalhos : atual.atalhos.filter((item) => item !== rota) }))
  }

  return <section className="page">
    <PageHeader title="Personalizar menus" icon={ListTree}
      description="Organize o menu lateral da unidade. Cada pessoa vê as telas que pode acessar." />
    {mensagem && <p role={salvar.isError || !acesso ? 'alert' : 'status'}>{mensagem}</p>}
    {!acesso ? (
      <form className="panel form" onSubmit={(evento) => {
        evento.preventDefault()
        const form = evento.currentTarget
        void desbloquear(String(new FormData(form).get('senha')))
        form.reset()
      }}>
        <h2 className="panel__title">Confirmar acesso do titular</h2>
        <label className="field">
          <span className="field__label">Sua senha</span>
          <input className="field__input" name="senha" type="password" autoComplete="current-password" maxLength={72} required />
        </label>
        <Button type="submit" loading={autorizando} iconLeft={<KeyRound size={17} />}>Desbloquear editor</Button>
      </form>
    ) : <>
      <section className="panel form">
        <h2 className="panel__title">Grupos personalizados</h2>
        <div className="filters">
          <label className="field"><span className="field__label">Nome do grupo</span>
            <input className="field__input" value={novoGrupo} maxLength={50} onChange={(e) => setNovoGrupo(e.target.value)} />
          </label>
          <Button variant="secondary" iconLeft={<Plus size={16} />} disabled={!novoGrupo.trim() || preferencias.grupos.length >= 24}
            onClick={() => {
              setPreferencias((atual) => ({ ...atual, grupos: [...atual.grupos, { nome: novoGrupo.trim(), rotas: [] }] }))
              setNovoGrupo('')
            }}>Criar grupo</Button>
        </div>
        {preferencias.grupos.map((grupo, indice) => (
          <div className="card" key={indice}>
            <div className="filters">
              <input aria-label={`Nome do grupo ${indice + 1}`} className="field__input" value={grupo.nome} maxLength={50}
                onChange={(e) => setPreferencias((atual) => ({ ...atual, grupos: atual.grupos.map((item, i) =>
                  i === indice ? { ...item, nome: e.target.value } : item) }))} />
              <Button size="sm" variant="secondary" aria-label="Subir grupo" disabled={indice === 0}
                onClick={() => setPreferencias((atual) => ({ ...atual, grupos: mover(atual.grupos, indice, -1) }))}><ArrowUp size={16} /></Button>
              <Button size="sm" variant="secondary" aria-label="Descer grupo" disabled={indice === preferencias.grupos.length - 1}
                onClick={() => setPreferencias((atual) => ({ ...atual, grupos: mover(atual.grupos, indice, 1) }))}><ArrowDown size={16} /></Button>
              <Button size="sm" variant="ghost" aria-label="Remover grupo"
                onClick={() => setPreferencias((atual) => ({ ...atual, grupos: atual.grupos.filter((_, i) => i !== indice) }))}><Trash2 size={16} /></Button>
            </div>
            {grupo.rotas.map((rota, posicao) => (
              <div className="filters" key={rota}>
                <span>{nomes.get(rota) ?? rota}</span>
                {[-1, 1].map((sentido) => <Button key={sentido} size="sm" variant="ghost"
                  aria-label={`${sentido < 0 ? 'Subir' : 'Descer'} ${nomes.get(rota) ?? rota}`}
                  disabled={posicao + sentido < 0 || posicao + sentido >= grupo.rotas.length}
                  onClick={() => setPreferencias((atual) => ({ ...atual, grupos: atual.grupos.map((item, i) =>
                    i === indice ? { ...item, rotas: mover(item.rotas, posicao, sentido) } : item) }))}>
                  {sentido < 0 ? <ArrowUp size={16} /> : <ArrowDown size={16} />}
                </Button>)}
              </div>
            ))}
          </div>
        ))}
      </section>
      <section className="panel form">
        <h2 className="panel__title">Telas e atalhos</h2>
        <label className="field"><span className="field__label">Filtrar telas</span>
          <input className="field__input" type="search" value={filtro} onChange={(e) => setFiltro(e.target.value)} />
        </label>
        <div className="table-wrapper">
          <table className="table">
            <thead><tr><th>Tela</th><th>Grupo</th><th>Exibir</th><th>Fixar no acesso rápido</th></tr></thead>
            <tbody>{telas.map(({ to, label }) => {
              const visivel = !preferencias.ocultas.includes(to)
              return <tr key={to}>
                <td>{label}</td>
                <td><select aria-label={`Grupo de ${label}`} className="field__input"
                  value={preferencias.grupos.findIndex((grupo) => grupo.rotas.includes(to))}
                  onChange={(e) => mudarGrupo(to, Number(e.target.value))}>
                  <option value={-1}>Padrão</option>
                  {preferencias.grupos.map((grupo, indice) => <option value={indice} key={indice}>{grupo.nome}</option>)}
                </select></td>
                <td><input type="checkbox" aria-label={`Exibir ${label}`} checked={visivel}
                  onChange={(e) => alterarVisibilidade(to, e.target.checked)} /></td>
                <td><input type="checkbox" aria-label={`Fixar ${label}`} disabled={!visivel}
                  checked={preferencias.atalhos.includes(to)} onChange={(e) => setPreferencias((atual) => ({
                    ...atual, atalhos: e.target.checked ? [...atual.atalhos, to] : atual.atalhos.filter((rota) => rota !== to),
                  }))} /></td>
              </tr>
            })}</tbody>
          </table>
        </div>
        <div className="filters__actions">
          <Button loading={salvar.isPending} onClick={() => {
            setMensagem('')
            salvar.mutate({ autorizacao: acesso, mudancas: preferencias })
          }}>Salvar menu</Button>
          <Button variant="secondary" onClick={() => setPreferencias(padrao)}>Restaurar padrão</Button>
          <Button variant="ghost" onClick={() => setAcesso(null)}>Bloquear editor</Button>
        </div>
      </section>
    </>}
  </section>
}
