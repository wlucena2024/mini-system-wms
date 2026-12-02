import {
  Activity,
  ArrowLeftRight,
  BellRing,
  BookOpen,
  Boxes,
  ChevronDown,
  ClipboardCheck,
  ClipboardList,
  LayoutDashboard,
  LogOut,
  Package,
  PanelLeftClose,
  PanelLeftOpen,
  Plug,
  PackageCheck,
  Ruler,
  ScanBarcode,
  Send,
  Settings,
  SlidersHorizontal,
  Truck,
  Users,
  Wallet,
  Warehouse,
  X,
} from 'lucide-react'
import type { LucideIcon } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { NavLink, useLocation } from 'react-router-dom'
import { podeGerenciarUsuarios } from '../api/authTypes'
import { useAuth } from '../auth/AuthContext'
import {
  podeAcessarRota, ROTA_COLETOR_RECEBIMENTO, ROTA_DOCUMENTACAO_INTEGRACAO, ROTA_INTEGRACOES,
  ROTAS_COLETORES_SAIDA, TELAS_DASHBOARD, temPermissaoTela,
} from '../auth/permissoesTelas'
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

const GRUPOS: { id: string; label: string; icon: LucideIcon; secoes: { titulo?: string; items: NavItem[] }[] }[] = [
  { id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard, secoes: [{ items:
    TELAS_DASHBOARD.map(({ rota, nome }, index) => ({
      to: rota, label: nome, icon: [ClipboardList, Wallet, ClipboardCheck, Activity][index], end: true,
    })),
  }] },
  { id: 'dados-mestres', label: 'Cadastro de Dados Mestres', icon: Users, secoes: [{ items: [
    { to: '/configuracoes/dados-mestres/clientes', label: 'Clientes', icon: Users },
    { to: '/configuracoes/dados-mestres/fornecedores', label: 'Fornecedores', icon: Warehouse },
    { to: '/configuracoes/dados-mestres/transportadoras', label: 'Transportadoras', icon: Truck },
  ] }] },
  { id: 'cadastro', label: 'Cadastro de produto', icon: Package, secoes: [{ items: [
    { to: '/unidades', label: 'Unidades de medida', icon: Ruler },
    { to: '/produtos', label: 'Produtos', icon: Package },
  ] }] },
  { id: 'pedidos', label: 'Pedidos', icon: Send, secoes: [{ items: [
    { to: '/pedidos', label: 'Consultar pedidos', icon: Send, end: true },
    { to: '/pedidos/reservas', label: 'Reservas', icon: Boxes },
  ] }] },
  { id: 'entrada', label: 'Entrada', icon: PackageCheck, secoes: [{ items: [
    { to: '/recebimentos', label: 'Recebimento de mercadorias', icon: PackageCheck, end: true },
    { to: '/recebimentos/previsoes', label: 'Recebimentos previstos', icon: ClipboardList },
    { to: ROTA_COLETOR_RECEBIMENTO, label: 'Coletor de recebimento', icon: ScanBarcode },
  ] }] },
  { id: 'saida', label: 'Saída', icon: Truck, secoes: [{ items: [
    { to: ROTAS_COLETORES_SAIDA.separacao, label: 'Coletor de separação', icon: ScanBarcode },
    { to: '/fila-operacional', label: 'Fila operacional', icon: ClipboardList },
    { to: '/expedicoes', label: 'Expedição', icon: Truck },
    { to: '/cargas', label: 'Cargas e entregas', icon: Truck },
    { to: ROTAS_COLETORES_SAIDA.expedicao, label: 'Coletor de expedição', icon: ScanBarcode },
  ] }] },
  { id: 'estoque', label: 'Estoque', icon: Boxes, secoes: [{ items: [
    { to: '/estoque', label: 'Saldo de estoque', icon: Boxes },
    { to: '/estoque/enderecos', label: 'Endereçamento', icon: Boxes },
    { to: '/estoque/lotes', label: 'Lotes e validade', icon: Boxes },
    { to: '/estoque/retornos', label: 'Devoluções e avarias', icon: ArrowLeftRight },
    { to: '/estoque/transferencias', label: 'Transferências', icon: ArrowLeftRight },
    { to: '/estoque/inventario', label: 'Inventário', icon: Boxes },
    { to: '/movimentacoes', label: 'Movimentações', icon: ArrowLeftRight },
  ] }] },
  { id: 'configuracoes', label: 'Configurações', icon: Settings, secoes: [
    { titulo: 'Setup técnico', items: [{ to: '/estrategias', label: 'Estratégias', icon: SlidersHorizontal }] },
    { titulo: 'Integrações', items: [
      { to: ROTA_INTEGRACOES, label: 'Configurações de integração', icon: Plug, end: true },
      { to: ROTA_INTEGRACOES + '/logs', label: 'Logs de integração', icon: ClipboardList },
      { to: ROTA_DOCUMENTACAO_INTEGRACAO, label: 'Documentação da API', icon: BookOpen },
    ] },
    { titulo: 'Segurança', items: [{ to: '/configuracoes/usuarios', label: 'Usuários', icon: Users }] },
  ] },
]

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
  const coletorAtivo = useStatusColetor(temPermissaoTela(usuario, 'RECEBIMENTOS')).data?.ativo
  const coletoresSaidaAtivos = useStatusColetoresSaida(temPermissaoTela(usuario, 'EXPEDICOES')).data?.ativo
  const atalhoPermitido = (item: NavItem) => {
    if (item.to === ROTA_COLETOR_RECEBIMENTO && !coletorAtivo) return false
    if ((item.to === ROTAS_COLETORES_SAIDA.separacao || item.to === ROTAS_COLETORES_SAIDA.expedicao)
        && !coletoresSaidaAtivos) return false
    return podeAcessarRota(usuario, item.to.split('?')[0])
  }
  const atalhos = ACESSO_RAPIDO.filter(atalhoPermitido)
  const grupos = GRUPOS.map((grupo) => ({ ...grupo,
    secoes: grupo.secoes.map((secao) => ({ ...secao, items: secao.items.filter(atalhoPermitido) }))
      .filter((secao) => secao.items.length > 0),
  })).filter((grupo) => grupo.secoes.length > 0)
  const ativo = grupos.find(({ secoes }) => secoes.some(({ items }) => items.some((item) => item.to.split('?')[0] === pathname)))?.id
  const [grupoAberto, setGrupoAberto] = useState(ativo)
  const fecharRef = useRef<HTMLButtonElement>(null)
  const navRef = useRef<HTMLElement>(null)
  const compacto = collapsed && !open
  const gestor = podeGerenciarUsuarios(usuario)
  useEffect(() => { setGrupoAberto(ativo) }, [ativo, pathname])
  useEffect(() => {
    if (open) fecharRef.current?.focus()
  }, [open])
  useEffect(() => {
    const nav = navRef.current
    if (!nav) return
    if (compacto) {
      nav.scrollTop = 0
      return
    }
    const submenu = grupoAberto ? nav.querySelector(`#sidebar-grupo-${grupoAberto}`) : null
    const alvo = submenu ?? (ativo ? null : nav.querySelector('[aria-current="page"]'))
    if (!alvo) return
    const viewport = nav.getBoundingClientRect()
    const item = alvo.getBoundingClientRect()
    if (item.bottom > viewport.bottom - 4) nav.scrollTop += item.bottom - viewport.bottom + 4
    else if (item.top < viewport.top + 4) nav.scrollTop -= viewport.top - item.top + 4
  }, [ativo, compacto, grupoAberto, open, pathname])
  const alertasQuery = useResumoAlertas(temPermissaoTela(usuario, 'ALERTAS'))
  const naoLidos = alertasQuery.data?.naoLidos ?? 0
  const papel = usuario && (usuario.perfil === 'OPERADOR' && gestor ? 'Supervisor delegado' : ROTULO_PERFIL[usuario.perfil])

  function link({ to, label, icon: Icon, end, alertBadge }: NavItem) {
    const contagem = alertBadge && naoLidos > 0 ? naoLidos : 0
    return (
      <NavLink key={to} to={to} end={end} title={compacto ? label : undefined}
        aria-label={contagem ? `${label}, ${contagem} não lidos` : label} onClick={onNavigate}
        className={({ isActive }) => isActive ? 'sidebar__link sidebar__link--active' : 'sidebar__link'}>
        <span className="sidebar__nav-icon" aria-hidden="true"><Icon size={18} /></span>
        <span className="sidebar__label">{label}</span>
        {contagem > 0 && (
          <b className="sidebar__badge" aria-hidden="true">{contagem > 99 ? '99+' : contagem}</b>
        )}
      </NavLink>
    )
  }

  return (
      <aside id="pontewms-sidebar" className={open ? 'sidebar sidebar--open' : 'sidebar'}
        role={open ? 'dialog' : undefined} aria-modal={open || undefined} aria-label="Menu operacional">
        <header className="sidebar__header">
          <NavLink className="sidebar__brand" to="/" end aria-label="PonteWMS, início" title={compacto ? 'PonteWMS' : undefined} onClick={onNavigate}>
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
        <nav ref={navRef} className="sidebar__nav" aria-label="Navegação operacional">
          {atalhos.length > 0 && <div className="sidebar__quick-links">{atalhos.map(link)}</div>}
          {grupos.map(({ id, label, icon: Icon, secoes }) => {
            const expandido = !compacto && grupoAberto === id
            return (
              <div key={id} className={ativo === id ? 'sidebar__branch sidebar__branch--active' : 'sidebar__branch'}>
                <button type="button" className="sidebar__link sidebar__group"
                  aria-label={label} aria-expanded={expandido} aria-controls={`sidebar-grupo-${id}`} title={compacto ? label : undefined}
                  onClick={() => {
                    if (compacto) onToggleCollapse?.()
                    setGrupoAberto(expandido ? undefined : id)
                  }}>
                  <span className="sidebar__nav-icon" aria-hidden="true"><Icon size={18} /></span>
                  <span className="sidebar__label">{label}</span>
                  <ChevronDown size={15} className="sidebar__chevron" aria-hidden="true" />
                </button>
                <div id={`sidebar-grupo-${id}`} className="sidebar__submenu" hidden={!expandido}>
                  {secoes.map(({ titulo, items }) => (
                    <div key={titulo ?? id}>
                      {titulo && <p className="sidebar__section-label">{titulo}</p>}
                      {items.map(link)}
                    </div>
                  ))}
                </div>
              </div>
            )
          })}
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
