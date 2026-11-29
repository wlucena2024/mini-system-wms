import { Menu } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Outlet, useLocation } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { Sidebar } from './Sidebar.tsx'

const COLLAPSE_STORAGE_KEY = 'aurax.sidebar.collapsed'

// Mapa rota → título exibido na topbar.
const TITLE_BY_PATH: Record<string, string> = {
  '/': 'Dashboard',
  '/alertas': 'Central de Alertas',
  '/unidades': 'Unidades',
  '/produtos': 'Produtos',
  '/estoque': 'Estoque',
  '/movimentacoes': 'Movimentações',
  '/recebimentos': 'Recebimentos',
  '/pedidos': 'Pedidos',
  '/expedicoes': 'Expedições',
  '/estrategias': 'Estratégias',
}

export function Layout() {
  const { pathname } = useLocation()
  const { usuario } = useAuth()
  const [drawerOpen, setDrawerOpen] = useState(false)
  // Estado recolhido da sidebar (desktop), lembrado entre sessões.
  const [collapsed, setCollapsed] = useState<boolean>(() => {
    if (typeof window === 'undefined') {
      return false
    }
    return window.localStorage.getItem(COLLAPSE_STORAGE_KEY) === 'true'
  })

  const title = TITLE_BY_PATH[pathname] ?? 'PonteWMS'

  // Persiste a preferência de recolhimento.
  useEffect(() => {
    window.localStorage.setItem(COLLAPSE_STORAGE_KEY, String(collapsed))
  }, [collapsed])

  // Fecha o drawer ao navegar.
  useEffect(() => {
    setDrawerOpen(false)
  }, [pathname])

  // Fecha o drawer com Esc.
  useEffect(() => {
    if (!drawerOpen) {
      return
    }
    function onKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        setDrawerOpen(false)
      }
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [drawerOpen])

  return (
    <div className={collapsed ? 'app-shell app-shell--collapsed' : 'app-shell'}>
      <Sidebar
        open={drawerOpen}
        collapsed={collapsed}
        onToggleCollapse={() => setCollapsed((c) => !c)}
      />
      <div
        className={drawerOpen ? 'drawer-overlay drawer-overlay--open' : 'drawer-overlay'}
        onClick={() => setDrawerOpen(false)}
        aria-hidden="true"
      />
      <div className="app-shell__main">
        <header className="topbar">
          {/* Mobile: abre o drawer. O botão de recolher fica dentro da sidebar. */}
          <button
            type="button"
            className="hamburger"
            onClick={() => setDrawerOpen((open) => !open)}
            aria-label="Abrir menu"
            aria-expanded={drawerOpen}
          >
            <Menu size={20} aria-hidden="true" />
          </button>
          <h1 className="topbar__title">{title}</h1>
          {usuario?.armazemNome && (
            <div className="topbar__actions">
              <span className="topbar__armazem">{usuario.armazemNome}</span>
            </div>
          )}
        </header>
        <main className="content">
          <div className="content__inner">
            <Outlet />
          </div>
        </main>
      </div>
    </div>
  )
}
