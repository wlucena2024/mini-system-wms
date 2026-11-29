import {
  ArrowLeftRight,
  BellRing,
  Boxes,
  LayoutDashboard,
  LogOut,
  Package,
  PanelLeftClose,
  PanelLeftOpen,
  PackageCheck,
  Ruler,
  Send,
  SlidersHorizontal,
  Truck,
  Warehouse,
} from 'lucide-react'
import type { LucideIcon } from 'lucide-react'
import { NavLink } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { useAlertas } from '../hooks/useAlertas'

interface NavItem {
  to: string
  label: string
  icon: LucideIcon
  end?: boolean
  /** Exibe o contador de alertas nao lidos ao lado do item. */
  alertBadge?: boolean
}

const NAV_ITEMS: NavItem[] = [
  { to: '/', label: 'Dashboard', icon: LayoutDashboard, end: true },
  { to: '/alertas', label: 'Central de Alertas', icon: BellRing, alertBadge: true },
  { to: '/unidades', label: 'Unidades', icon: Ruler },
  { to: '/produtos', label: 'Produtos', icon: Package },
  { to: '/estoque', label: 'Estoque', icon: Boxes },
  { to: '/movimentacoes', label: 'Movimentações', icon: ArrowLeftRight },
  { to: '/recebimentos', label: 'Recebimentos', icon: PackageCheck },
  { to: '/pedidos', label: 'Pedidos', icon: Send },
  { to: '/expedicoes', label: 'Expedições', icon: Truck },
  { to: '/estrategias', label: 'Estratégias', icon: SlidersHorizontal },
]

interface SidebarProps {
  /** Controla o estado off-canvas do drawer em telas < 1024px. */
  open?: boolean
  /** Modo recolhido (só ícones) no desktop. */
  collapsed?: boolean
  /** Recolhe/expande o menu (botão fica dentro da própria sidebar). */
  onToggleCollapse?: () => void
}

const ROTULO_PERFIL = { SUPERVISOR: 'Supervisor', OPERADOR: 'Operador', MASTER: 'Administrador' } as const

function iniciais(nome: string): string {
  const partes = nome.trim().split(/\s+/).filter(Boolean)
  const letras = (partes[0]?.[0] ?? '') + (partes.length > 1 ? partes[partes.length - 1][0] : '')
  return letras.toUpperCase() || '?'
}

export function Sidebar({ open = false, collapsed = false, onToggleCollapse }: SidebarProps) {
  const { usuario, sair } = useAuth()
  const alertasQuery = useAlertas()
  const naoLidos = alertasQuery.data?.length ?? 0
  const className = ['sidebar', open ? 'sidebar--open' : '']
      .filter(Boolean)
      .join(' ')
  return (
      <aside className={className}>
        <div className="sidebar__brand" title={collapsed ? 'PonteWMS' : undefined}>
          <span className="brand-mark" aria-hidden="true"><Warehouse size={20} /></span>
          <span className="sidebar__brand-text">
            <span className="sidebar__wordmark">PonteWMS</span>
          </span>
        </div>
        <nav className="sidebar__nav" aria-label="Principal">
          {NAV_ITEMS.map(({ to, label, icon: Icon, end, alertBadge }) => (
              <NavLink
                  key={to}
                  to={to}
                  end={end}
                  // Quando recolhida, o label vira tooltip nativo (title).
                  title={collapsed ? label : undefined}
                  className={({ isActive }) =>
                      isActive ? 'sidebar__link sidebar__link--active' : 'sidebar__link'
                  }
              >
                <Icon size={18} aria-hidden="true" />
                <span>{label}</span>
                {alertBadge && naoLidos > 0 && (
                    <b className="sidebar__badge" aria-label={`${naoLidos} alertas não lidos`}>
                      {naoLidos > 99 ? '99+' : naoLidos}
                    </b>
                )}
              </NavLink>
          ))}
        </nav>

        <div className="sidebar__footer">
          {usuario && (
            <div
              className="sidebar__user"
              title={collapsed ? `${usuario.nome} · ${usuario.armazemNome ?? ''}` : undefined}
            >
              <span className="sidebar__avatar" aria-hidden="true">
                {iniciais(usuario.nome)}
              </span>
              <span className="sidebar__user-text">
                <span className="sidebar__user-name">{usuario.nome}</span>
                <span className="sidebar__user-sub">
                  {ROTULO_PERFIL[usuario.perfil]}
                  {usuario.armazemNome ? ` · ${usuario.armazemNome}` : ''}
                </span>
              </span>
            </div>
          )}
          <button
            type="button"
            className="sidebar__link sidebar__action sidebar__collapse"
            onClick={onToggleCollapse}
            aria-label={collapsed ? 'Expandir menu lateral' : 'Recolher menu lateral'}
            aria-pressed={collapsed}
            title={collapsed ? 'Expandir menu' : undefined}
          >
            {collapsed ? (
              <PanelLeftOpen size={18} aria-hidden="true" />
            ) : (
              <PanelLeftClose size={18} aria-hidden="true" />
            )}
            <span>{collapsed ? 'Expandir menu' : 'Recolher menu'}</span>
          </button>
          <button
            type="button"
            className="sidebar__link sidebar__action"
            onClick={() => sair()}
            title={collapsed ? 'Sair' : undefined}
          >
            <LogOut size={18} aria-hidden="true" />
            <span>Sair</span>
          </button>
        </div>
      </aside>
  )
}
