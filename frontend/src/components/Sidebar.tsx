import {
  Activity,
  ArrowLeftRight,
  BellRing,
  BookOpen,
  Boxes,
  CalendarDays,
  ChevronDown,
  ClipboardCheck,
  ClipboardList,
  LayoutDashboard,
  FlaskConical,
  LogOut,
  ListTree,
  Package,
  PanelLeftClose,
  PanelLeftOpen,
  Plug,
  PackageCheck,
  Ruler,
  ScanBarcode,
  Search,
  Send,
  Settings,
  SlidersHorizontal,
  Target,
  Truck,
  Users,
  Wallet,
  Warehouse,
  X,
} from 'lucide-react'
import type { LucideIcon } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { matchPath, NavLink, useLocation, useNavigate } from 'react-router-dom'
import { podeGerenciarUsuarios } from '../api/authTypes'
import { chaveMenu, obterMenu } from '../api/menu'
import { useAuth } from '../auth/AuthContext'
import {
  podeAcessarRota, ROTA_COLETOR_RECEBIMENTO, ROTA_DOCUMENTACAO_INTEGRACAO, ROTA_INTEGRACOES,
  ROTAS_COLETORES_SAIDA, TELAS_DASHBOARD, temPermissaoTela,
} from '../auth/permissoesTelas'
import { normalizarSlug } from '../auth/rotaUnidade'
import { useResumoAlertas } from '../hooks/useAlertas'
import { useStatusColetor } from '../hooks/useRecebimentos'
import { useStatusColetoresSaida } from '../hooks/useExpedicoes'

interface NavItem {
  to: string
  label: string
  icon: LucideIcon
  end?: boolean
  /** Exibe o contador de alertas nao lidos ao lado do item. */
  alertBadge?: boolean
}

const ACESSO_RAPIDO: NavItem[] = [
  { to: '/alertas', label: 'Central de Alertas', icon: BellRing, alertBadge: true },
]

type NavSection =
  | { id: string; titulo: string; items: NavItem[] }
  | { id?: undefined; titulo?: undefined; items: NavItem[] }

const GRUPOS: { id: string; label: string; icon: LucideIcon; secoes: NavSection[] }[] = [
  { id: 'portaria', label: 'Portaria', icon: CalendarDays, secoes: [{ items: [
    { to: '/agenda-docas', label: 'Agenda de docas', icon: CalendarDays, end: true },
  ] }] },
  { id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard, secoes: [{ items:
    TELAS_DASHBOARD.map(({ rota, nome }, index) => ({
      to: rota, label: nome, icon: [ClipboardList, Wallet, ClipboardCheck, Activity, Target][index], end: true,
    })),
  }] },
  { id: 'pedidos', label: 'Pedidos', icon: Send, secoes: [{ items: [
    { to: '/pedidos', label: 'Consultar pedidos', icon: Send, end: true },
    { to: '/pedidos/reservas', label: 'Reservas', icon: Boxes },
  ] }] },
  { id: 'entrada', label: 'Entrada', icon: PackageCheck, secoes: [{ items: [
    { to: '/recebimentos', label: 'Recebimento de mercadorias', icon: PackageCheck, end: true },
    { to: '/recebimentos/previsoes', label: 'Recebimentos previstos', icon: ClipboardList },
    { to: ROTA_COLETOR_RECEBIMENTO, label: 'Coletor de recebimento', icon: ScanBarcode },
  ] }] },
  { id: 'saida', label: 'Saída', icon: Truck, secoes: [
    { id: 'preparacao', titulo: 'Separação e conferência', items: [
      { to: '/fila-operacional', label: 'Fila operacional', icon: ClipboardList, end: true },
      { to: '/fila-operacional/ondas', label: 'Ondas de separação', icon: ClipboardCheck },
      { to: ROTAS_COLETORES_SAIDA.separacao, label: 'Coletor de separação', icon: ScanBarcode },
    ] },
    { id: 'expedicao', titulo: 'Expedição e entregas', items: [
      { to: '/expedicoes', label: 'Expedição', icon: Truck },
      { to: ROTAS_COLETORES_SAIDA.expedicao, label: 'Coletor de expedição', icon: ScanBarcode },
      { to: '/cargas', label: 'Cargas e entregas', icon: Truck },
    ] },
  ] },
  { id: 'estoque', label: 'Estoque', icon: Boxes, secoes: [
    { id: 'saldos', titulo: 'Saldos e movimentações', items: [
      { to: '/estoque', label: 'Saldo de estoque', icon: Boxes, end: true },
      { to: '/estoque/enderecos', label: 'Endereçamento', icon: Boxes },
      { to: '/estoque/armazenagem', label: 'Armazenagem', icon: Warehouse },
      { to: '/movimentacoes', label: 'Movimentações', icon: ArrowLeftRight },
      { to: '/estoque/transferencias', label: 'Transferências', icon: ArrowLeftRight },
    ] },
    { id: 'lotes', titulo: 'Lotes e devoluções', items: [
      { to: '/estoque/lotes', label: 'Lotes e validade', icon: Boxes, end: true },
      { to: '/estoque/lotes/rastreabilidade', label: 'Rastreabilidade de lotes', icon: Search },
      { to: '/estoque/retornos', label: 'Devoluções e avarias', icon: ArrowLeftRight },
    ] },
    { id: 'inventario', titulo: 'Inventário e reposição', items: [
      { to: '/estoque/inventario', label: 'Inventário', icon: Boxes, end: true },
      { to: '/estoque/inventario/ciclos', label: 'Inventário cíclico', icon: ClipboardCheck },
      { to: '/estoque/reposicao', label: 'Reposição entre unidades', icon: ArrowLeftRight },
      { to: '/estoque/reposicao-interna', label: 'Reposição interna', icon: ArrowLeftRight },
      { to: '/estoque/conciliacao', label: 'Conciliação de estoque', icon: ClipboardCheck },
    ] },
  ] },
  { id: 'dados-mestres', label: 'Cadastro de Dados Mestres', icon: Users, secoes: [{ items: [
    { to: '/configuracoes/dados-mestres/clientes', label: 'Clientes', icon: Users },
    { to: '/configuracoes/dados-mestres/fornecedores', label: 'Fornecedores', icon: Warehouse },
    { to: '/configuracoes/dados-mestres/transportadoras', label: 'Transportadoras', icon: Truck },
  ] }] },
  { id: 'cadastro', label: 'Cadastro de produto', icon: Package, secoes: [{ items: [
    { to: '/unidades', label: 'Unidades de medida', icon: Ruler },
    { to: '/produtos', label: 'Produtos', icon: Package },
  ] }] },
  { id: 'configuracoes', label: 'Configurações', icon: Settings, secoes: [
    { items: [
      { to: '/estrategias', label: 'Estratégias', icon: SlidersHorizontal },
      { to: '/configuracoes/usuarios', label: 'Usuários', icon: Users },
    ] },
    { id: 'integracoes', titulo: 'Integrações', items: [
      { to: ROTA_INTEGRACOES, label: 'Configurações de integração', icon: Plug, end: true },
      { to: ROTA_INTEGRACOES + '/logs', label: 'Logs de integração', icon: ClipboardList },
      { to: ROTA_DOCUMENTACAO_INTEGRACAO, label: 'Documentação da API', icon: BookOpen },
    ] },
  ] },
]

export const CATALOGO_MENU = [...ACESSO_RAPIDO, ...GRUPOS.flatMap(({ secoes }) => secoes.flatMap(({ items }) => items))]
const ITENS_POR_ROTA = new Map(CATALOGO_MENU.map((item) => [item.to, item]))
const MENU_EDITOR: NavItem = { to: '/configuracoes/menus', label: 'Personalizar menus', icon: ListTree, end: true }
const ROTEIRO_DEMO: NavItem = { to: '/demonstracao', label: 'Roteiro de demonstração', icon: FlaskConical, end: true }

interface SidebarProps {
  /** Controla o estado off-canvas do drawer em telas < 1024px. */
  open?: boolean
  /** Modo recolhido (só ícones) no desktop. */
  collapsed?: boolean
  /** Recolhe/expande o menu (botão fica dentro da própria sidebar). */
  onToggleCollapse?: () => void
  onNavigate?: () => void
  onClose?: () => void
}

const ROTULO_PERFIL = { SUPERVISOR: 'Supervisor', OPERADOR: 'Operador', MASTER: 'Administrador' } as const

function iniciais(nome: string): string {
  const partes = nome.trim().split(/\s+/).filter(Boolean)
  const letras = (partes[0]?.[0] ?? '') + (partes.length > 1 ? partes[partes.length - 1][0] : '')
  return letras.toUpperCase() || '?'
}

export function Sidebar({ open = false, collapsed = false, onToggleCollapse, onNavigate, onClose }: SidebarProps) {
  const { usuario, sair } = useAuth()
  const { pathname } = useLocation()
  const navigate = useNavigate()
  const menu = useQuery({ queryKey: chaveMenu(usuario?.armazemId), queryFn: obterMenu,
    enabled: !!usuario?.armazemId, staleTime: 30_000, refetchOnWindowFocus: true })
  const coletorAtivo = useStatusColetor(temPermissaoTela(usuario, 'RECEBIMENTOS')).data?.ativo
  const coletoresSaidaAtivos = useStatusColetoresSaida(temPermissaoTela(usuario, 'EXPEDICOES')).data?.ativo
  const atalhoPermitido = (item: NavItem) => {
    if (item.to === ROTA_COLETOR_RECEBIMENTO && !coletorAtivo) return false
    if ((item.to === ROTAS_COLETORES_SAIDA.separacao || item.to === ROTAS_COLETORES_SAIDA.expedicao)
        && !coletoresSaidaAtivos) return false
    return podeAcessarRota(usuario, item.to.split('?')[0])
  }
  const preferencias = menu.data?.versao ? menu.data.preferencias : undefined
  const ocultas = new Set(preferencias?.ocultas)
  const agrupadas = new Set(preferencias?.grupos.flatMap((grupo) => grupo.rotas))
  const itensVisiveis = (rotas: string[]) => rotas.flatMap((rota) => {
    const item = ITENS_POR_ROTA.get(rota)
    return item && !ocultas.has(rota) && atalhoPermitido(item) ? [item] : []
  })
  const atalhos = preferencias ? itensVisiveis(preferencias.atalhos) : ACESSO_RAPIDO.filter(atalhoPermitido)
  if (usuario?.demonstracao) atalhos.unshift(ROTEIRO_DEMO)
  const gruposPersonalizados: typeof GRUPOS = preferencias?.grupos.map((grupo, indice) => ({
    id: 'custom-' + indice, label: grupo.nome, icon: ListTree, secoes: [{ items: itensVisiveis(grupo.rotas) }],
  })) ?? []
  const gruposPadrao = GRUPOS.map((grupo) => ({
    ...grupo, secoes: grupo.secoes.map((secao) => ({ ...secao,
      items: secao.items.filter((item) => !ocultas.has(item.to) && !agrupadas.has(item.to) && atalhoPermitido(item)),
    })),
  }))
  if (usuario?.perfil === 'SUPERVISOR') {
    gruposPadrao.find(({ id }) => id === 'configuracoes')?.secoes.push({ items: [MENU_EDITOR] })
  }
  const grupos = [...gruposPersonalizados, ...gruposPadrao].map((grupo) => ({ ...grupo,
    secoes: grupo.secoes
      .filter((secao) => secao.items.length > 0),
  })).filter((grupo) => grupo.secoes.length > 0)
  const rotaAtiva = pathname.replace(/\/+$/, '') || '/'
  const contemRotaAtiva = ({ items }: NavSection) => items.some(({ to, end = false }) =>
    matchPath({ path: to, end }, rotaAtiva) !== null)
  const grupoAtivo = grupos.find(({ secoes }) => secoes.some(contemRotaAtiva))
  const ativo = grupoAtivo?.id
  const secaoAtiva = grupoAtivo?.secoes.find(contemRotaAtiva)?.id
  const [grupoAberto, setGrupoAberto] = useState(ativo)
  const [secaoAberta, setSecaoAberta] = useState(secaoAtiva)
  const [busca, setBusca] = useState('')
  const fecharRef = useRef<HTMLButtonElement>(null)
  const navRef = useRef<HTMLElement>(null)
  const buscaRef = useRef<HTMLInputElement>(null)
  const focarBuscaAoExpandir = useRef(false)
  const compacto = collapsed && !open
  const gestor = podeGerenciarUsuarios(usuario)
  const termo = normalizarSlug(busca)
  const pesquisando = !compacto && busca.trim() !== ''
  const termos = termo.split('-')
  const catalogoVisivel = [
    ...atalhos.map((item) => ({ item, caminho: 'Acesso rápido' })),
    ...grupos.flatMap(({ label, secoes }) => secoes.flatMap(({ titulo, items }) =>
      items.map((item) => ({ item, caminho: titulo ? `${label} › ${titulo}` : label })))),
  ]
  const visiveis = new Set(catalogoVisivel.map(({ item }) => item.to))
  const resultados = termo ? [...new Map([
    ...catalogoVisivel,
    ...CATALOGO_MENU.filter((item) => !visiveis.has(item.to) && atalhoPermitido(item))
      .map((item) => ({ item, caminho: 'Telas disponíveis' })),
  ].map((resultado) => [resultado.item.to, resultado])).values()]
    .map((resultado) => ({ ...resultado, nome: normalizarSlug(resultado.item.label) }))
    .filter(({ nome, caminho }) => {
      const indice = `${nome}-${normalizarSlug(caminho)}`
      return termos.every((palavra) => indice.includes(palavra))
    })
    .sort((a, b) => Number(b.nome.startsWith(termo)) - Number(a.nome.startsWith(termo))) : []

  useEffect(() => {
    setGrupoAberto(ativo)
    setSecaoAberta(secaoAtiva)
  }, [ativo, secaoAtiva, pathname])
  useEffect(() => setBusca(''), [pathname, open, compacto])
  useEffect(() => {
    if (compacto || !focarBuscaAoExpandir.current) return
    focarBuscaAoExpandir.current = false
    buscaRef.current?.focus()
  }, [compacto])
  useEffect(() => {
    if (!open) return
    const frame = requestAnimationFrame(() => fecharRef.current?.focus({ preventScroll: true }))
    return () => cancelAnimationFrame(frame)
  }, [open])
  useEffect(() => {
    const nav = navRef.current
    if (!nav) return
    if (compacto || pesquisando) {
      nav.scrollTop = 0
      return
    }
    const submenu = grupoAberto ? nav.querySelector(`#sidebar-grupo-${grupoAberto}`) : null
    const branch = submenu?.parentElement
    const secao = secaoAberta ? submenu?.querySelector(`#sidebar-secao-${secaoAberta}`) : null
    const selecionado = (branch ?? nav).querySelector('[aria-current="page"]:not([hidden] *)')
    const viewport = nav.getBoundingClientRect()
    const alvo = branch && branch.offsetHeight <= viewport.height - 8
      ? branch : selecionado ?? secao?.previousElementSibling ?? branch?.firstElementChild
    if (!alvo) return
    const item = alvo.getBoundingClientRect()
    if (item.bottom > viewport.bottom - 4) nav.scrollTop += item.bottom - viewport.bottom + 4
    else if (item.top < viewport.top + 4) nav.scrollTop -= viewport.top - item.top + 4
  }, [ativo, compacto, grupoAberto, open, pathname, pesquisando, secaoAberta, termo])
  const alertasQuery = useResumoAlertas(temPermissaoTela(usuario, 'ALERTAS'))
  const naoLidos = alertasQuery.data?.naoLidos ?? 0
  const papel = usuario && (usuario.perfil === 'OPERADOR' && gestor ? 'Supervisor delegado' : ROTULO_PERFIL[usuario.perfil])

  function aoNavegar() {
    setBusca('')
    onNavigate?.()
  }

  function limparBusca() {
    setBusca('')
    buscaRef.current?.focus()
  }

  function link({ to, label, icon: Icon, end, alertBadge }: NavItem, caminho?: string) {
    const contagem = alertBadge && naoLidos > 0 ? naoLidos : 0
    const nome = caminho ? `${label}, ${caminho}` : label
    return (
      <NavLink key={to} to={to} end={end} title={compacto ? label : undefined}
        aria-label={contagem ? `${nome}, ${contagem} não lidos` : nome} onClick={aoNavegar}
        className={({ isActive }) => isActive ? 'sidebar__link sidebar__link--active' : 'sidebar__link'}>
        <span className="sidebar__nav-icon" aria-hidden="true"><Icon size={18} /></span>
        {caminho ? <span className="sidebar__result-text">
          <span className="sidebar__label">{label}</span><small>{caminho}</small>
        </span> : <span className="sidebar__label">{label}</span>}
        {contagem > 0 && (
          <b className="sidebar__badge" aria-hidden="true">{contagem > 99 ? '99+' : contagem}</b>
        )}
      </NavLink>
    )
  }

  return (
      <aside id="pontewms-sidebar" className={open ? 'sidebar sidebar--open' : 'sidebar'}
        role={open ? 'dialog' : undefined} aria-modal={open || undefined} aria-label="Menu operacional"
        onKeyDown={(evento) => {
          if (evento.key !== 'Escape' || !pesquisando) return
          evento.preventDefault()
          limparBusca()
        }}>
        <header className="sidebar__header">
          <NavLink className="sidebar__brand" to="/" end aria-label="PonteWMS, início" title={compacto ? 'PonteWMS' : undefined} onClick={aoNavegar}>
            <span className="brand-mark" aria-hidden="true"><Warehouse size={21} /></span>
            <span className="sidebar__wordmark" aria-hidden="true">Ponte<span>WMS</span></span>
          </NavLink>
          <button type="button" className="sidebar__icon-button sidebar__collapse" onClick={onToggleCollapse}
            aria-label={collapsed ? 'Expandir menu lateral' : 'Recolher menu lateral'}
            title={collapsed ? 'Expandir menu' : 'Recolher menu'}>
            {collapsed ? <PanelLeftOpen size={17} aria-hidden="true" /> : <PanelLeftClose size={17} aria-hidden="true" />}
          </button>
          <button ref={fecharRef} type="button" className="sidebar__icon-button sidebar__close" onClick={onClose}
            aria-label="Fechar menu lateral"><X size={21} aria-hidden="true" /></button>
        </header>
        {compacto ? <button type="button" className="sidebar__icon-button sidebar__search-toggle" aria-label="Pesquisar telas"
          title="Pesquisar telas" onClick={() => {
            focarBuscaAoExpandir.current = true
            onToggleCollapse?.()
          }}><Search size={18} aria-hidden="true" /></button> : (
          <form className="sidebar__search" role="search" aria-label="Busca de telas" onSubmit={(evento) => {
            evento.preventDefault()
            const primeiro = resultados[0]
            if (!primeiro) return
            navigate(primeiro.item.to)
            aoNavegar()
          }}>
            <button type="submit" className="sidebar__search-submit" aria-label="Abrir o primeiro resultado da pesquisa"
              disabled={!resultados.length}><Search size={16} aria-hidden="true" /></button>
            <input ref={buscaRef} type="search" aria-label="Pesquisar telas" placeholder="Pesquisar telas…"
              autoComplete="off" autoCorrect="off" spellCheck={false} value={busca} aria-controls="pontewms-sidebar-nav"
              onChange={(evento) => setBusca(evento.target.value)} onKeyDown={(evento) => {
                if (evento.key !== 'ArrowDown' || !resultados.length) return
                evento.preventDefault()
                navRef.current?.querySelector('a')?.focus()
              }} />
            {busca && <button type="button" aria-label="Limpar pesquisa" onClick={limparBusca}><X size={16} aria-hidden="true" /></button>}
          </form>
        )}
        <nav ref={navRef} id="pontewms-sidebar-nav" className="sidebar__nav" aria-label="Navegação operacional">
          {pesquisando ? <>
            <p className="sidebar__search-status" role="status">{resultados.length
              ? `${resultados.length} ${resultados.length === 1 ? 'tela encontrada' : 'telas encontradas'}`
              : 'Nenhuma tela encontrada.'}</p>
            {resultados.map(({ item, caminho }) => link(item, caminho))}
          </> : <>
          {atalhos.length > 0 && <div className="sidebar__quick-links">{atalhos.map((item) => link(item))}</div>}
          {grupos.map(({ id, label, icon: Icon, secoes }) => {
            const expandido = !compacto && grupoAberto === id
            return (
              <div key={id} className={ativo === id ? 'sidebar__branch sidebar__branch--active' : 'sidebar__branch'}>
                <button type="button" className="sidebar__link sidebar__group"
                  aria-label={label} aria-expanded={expandido} aria-controls={`sidebar-grupo-${id}`} title={compacto ? label : undefined}
                  onClick={() => {
                    if (compacto) onToggleCollapse?.()
                    setGrupoAberto(expandido ? undefined : id)
                    setSecaoAberta(expandido ? undefined : id === ativo ? secaoAtiva : secoes[0].id)
                  }}>
                  <span className="sidebar__nav-icon" aria-hidden="true"><Icon size={18} /></span>
                  <span className="sidebar__label">{label}</span>
                  <ChevronDown size={15} className="sidebar__chevron" aria-hidden="true" />
                </button>
                <div id={`sidebar-grupo-${id}`} className="sidebar__submenu" hidden={!expandido}>
                  {secoes.map(({ id: secaoId, titulo, items }) => {
                    if (!secaoId || secoes.length === 1 || items.length === 1) {
                      return <div key={secaoId ?? id}>{items.map((item) => link(item))}</div>
                    }
                    const secaoExpandida = secaoAberta === secaoId
                    const painelId = `sidebar-secao-${secaoId}`
                    return (
                      <div key={secaoId}>
                        <button type="button"
                          className={secaoAtiva === secaoId ? 'sidebar__section-toggle sidebar__section-toggle--active' : 'sidebar__section-toggle'}
                          aria-expanded={secaoExpandida} aria-controls={painelId}
                          onClick={() => setSecaoAberta(secaoExpandida ? undefined : secaoId)}>
                          {titulo}
                          <ChevronDown size={14} className="sidebar__chevron" aria-hidden="true" />
                        </button>
                        <div id={painelId} className="sidebar__section-links" hidden={!secaoExpandida}>
                          {items.map((item) => link(item))}
                        </div>
                      </div>
                    )
                  })}
                </div>
              </div>
            )
          })}
          </>}
        </nav>

        <div className="sidebar__footer">
          {usuario && (
            <div
              className="sidebar__user"
              title={`${usuario.nome} · ${papel}`}
            >
              <span className="sidebar__avatar" aria-hidden="true">
                {iniciais(usuario.nome)}
              </span>
              <span className="sidebar__user-text">
                <span className="sidebar__user-name">{usuario.nome}</span>
                <span className="sidebar__user-sub">{papel}</span>
              </span>
            </div>
          )}
          <button type="button" className="sidebar__icon-button sidebar__logout" onClick={() => sair()}
            aria-label="Sair do PonteWMS" title="Sair">
            <LogOut size={18} aria-hidden="true" />
          </button>
        </div>
      </aside>
  )
}
