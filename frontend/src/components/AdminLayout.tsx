import { ArrowLeftRight, History, LayoutDashboard, LogOut, ShieldCheck, Wallet, Warehouse } from 'lucide-react'
import { NavLink, Outlet, useLocation } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { AlternarTema } from './AlternarTema'
import { Button } from './Button'

const destinos = [
  { rota: '/admin', nome: 'Visão geral', icon: LayoutDashboard },
  { rota: '/admin/unidades', nome: 'Unidades', icon: Warehouse },
  { rota: '/admin/licencas', nome: 'Licenças', icon: Wallet },
  { rota: '/admin/transferencias', nome: 'Transferências', icon: ArrowLeftRight },
  { rota: '/admin/historico', nome: 'Histórico', icon: History },
] as const

export function AdminLayout() {
  const { usuario, sair } = useAuth()
  const { pathname } = useLocation()
  const rota = pathname.replace(/\/+$/, '')
  const titulo = rota.endsWith('/usuarios') ? 'Usuários da unidade'
    : destinos.find((destino) => destino.rota === rota)?.nome ?? 'Administração'

  return (
    <div className="admin-shell admin-workspace">
      <a className="admin-skip" href="#admin-conteudo">Ir para o conteúdo</a>
      <aside className="admin-rail">
        <NavLink to="/admin" end className="admin-header__brand admin-rail__brand" aria-label="PonteWMS, visão geral">
          <span className="brand-mark" aria-hidden="true"><Warehouse size={20} /></span>
          <div className="admin-header__titles">
            <strong>Ponte<span>WMS</span></strong>
            <span>Administração geral</span>
          </div>
        </NavLink>
        <nav className="admin-nav" aria-label="Administração">
          {destinos.map(({ rota: destino, nome, icon: Icon }) => (
            <NavLink key={destino} to={destino} end={destino === '/admin'}>
              <Icon size={18} aria-hidden="true" /><span>{nome}</span>
            </NavLink>
          ))}
        </nav>
      </aside>
      <header className="admin-header">
        <span className="admin-header__context">{titulo}</span>
        <div className="admin-header__user">
          {usuario && (
            <div className="admin-header__identity">
              <ShieldCheck size={19} aria-hidden="true" />
              <span title={usuario.nome}>{usuario.nome}</span>
            </div>
          )}
          <AlternarTema />
          <Button
            variant="ghost"
            size="sm"
            className="admin-header__logout"
            iconLeft={<LogOut size={16} aria-hidden="true" />}
            onClick={() => sair()}
          >
            Sair
          </Button>
        </div>
      </header>
      <main className="admin-content" id="admin-conteudo" tabIndex={-1}>
        <Outlet />
      </main>
    </div>
  )
}
