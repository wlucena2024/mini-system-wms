import { Menu } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { Navigate, Outlet, useLocation } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { identificarTela, podeAcessarRota, primeiraRota, ROTA_GESTAO_USUARIOS } from '../auth/permissoesTelas'
import { EmptyState } from './EmptyState'
import { Sidebar } from './Sidebar.tsx'
import '../styles/sidebar.css'

const COLLAPSE_STORAGE_KEY = 'aurax.sidebar.collapsed'

export function Layout() {
  const { pathname } = useLocation()
  const { usuario } = useAuth()
  const [drawerOpen, setDrawerOpen] = useState(false)
  const menuRef = useRef<HTMLButtonElement>(null)
  const mainRef = useRef<HTMLDivElement>(null)
  const restaurarFoco = useRef(false)
  // Estado recolhido da sidebar (desktop), lembrado entre sessões.
  const [collapsed, setCollapsed] = useState<boolean>(() => {
    if (typeof window === 'undefined') {
      return false
    }
    return window.localStorage.getItem(COLLAPSE_STORAGE_KEY) === 'true'
  })

  const permiteTela = podeAcessarRota(usuario, pathname)
  const inicio = primeiraRota(usuario)
  const title = permiteTela ? identificarTela(pathname)?.nome ?? (pathname === ROTA_GESTAO_USUARIOS ? 'Usuários' : 'PonteWMS')
    : pathname === '/' ? 'Início' : 'Acesso restrito'

  // Persiste a preferência de recolhimento.
  useEffect(() => {
    window.localStorage.setItem(COLLAPSE_STORAGE_KEY, String(collapsed))
  }, [collapsed])

  // Fecha o drawer ao navegar.
  useEffect(() => {
    setDrawerOpen(false)
  }, [pathname])

  function fecharMenu() {
    restaurarFoco.current = true
    setDrawerOpen(false)
  }

  useEffect(() => {
    if (!drawerOpen) return
    const main = mainRef.current
    const desktop = window.matchMedia('(min-width: 1024px)')
    if (main) main.inert = true
    function onKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape' && !event.defaultPrevented) {
        event.preventDefault()
        fecharMenu()
      }
    }
    function aoRedimensionar(event: MediaQueryListEvent) {
      if (event.matches) setDrawerOpen(false)
    }
    document.addEventListener('keydown', onKeyDown)
    desktop.addEventListener('change', aoRedimensionar)
    return () => {
      if (main) main.inert = false
      document.removeEventListener('keydown', onKeyDown)
      desktop.removeEventListener('change', aoRedimensionar)
      if (restaurarFoco.current && !desktop.matches) requestAnimationFrame(() => menuRef.current?.focus())
      restaurarFoco.current = false
    }
  }, [drawerOpen])

  if (pathname === '/' && !permiteTela && inicio) return <Navigate to={inicio} replace />

  return (
    <div className={collapsed ? 'app-shell app-shell--collapsed' : 'app-shell'}>
      <Sidebar
        open={drawerOpen}
        collapsed={collapsed}
        onToggleCollapse={() => setCollapsed((c) => !c)}
        onNavigate={() => setDrawerOpen(false)}
        onClose={fecharMenu}
      />
      <div
        className={drawerOpen ? 'drawer-overlay drawer-overlay--open' : 'drawer-overlay'}
        onClick={fecharMenu}
        aria-hidden="true"
      />
      <div className="app-shell__main" ref={mainRef}>
        <header className="topbar">
          {/* Mobile: abre o drawer. O botão de recolher fica dentro da sidebar. */}
          <button
            ref={menuRef}
            type="button"
            className="hamburger"
            onClick={() => setDrawerOpen(true)}
            aria-label="Abrir menu"
            aria-expanded={drawerOpen}
            aria-controls="pontewms-sidebar"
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
            {permiteTela ? <Outlet /> : pathname === '/' ? (
              <EmptyState title="Nenhuma tela liberada" message="Peça ao supervisor da sua unidade para liberar as telas necessárias para o seu trabalho." />
            ) : (
              <EmptyState title="Acesso restrito" message="Seu usuário não tem permissão para acessar esta tela." />
            )}
          </div>
        </main>
      </div>
    </div>
  )
}
