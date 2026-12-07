import { ArrowLeftRight, History, LogOut, ShieldCheck, Warehouse } from 'lucide-react'
import { NavLink, Outlet } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { AlternarTema } from './AlternarTema'
import { Button } from './Button'

/** Casca da área do administrador geral: cabeçalho simples com usuário e Sair. */
export function AdminLayout() {
  const { usuario, sair } = useAuth()
  return (
    <div className="admin-shell">
      <header className="admin-header">
        <div className="admin-header__brand">
          <span className="brand-mark" aria-hidden="true"><Warehouse size={20} /></span>
          <div className="admin-header__titles">
            <strong>PonteWMS</strong>
            <span>Administração geral</span>
          </div>
        </div>
        <div className="admin-header__user">
          {usuario && (
            <div className="admin-header__identity">
              <ShieldCheck size={19} aria-hidden="true" />
              <span>{usuario.nome}</span>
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
      <main className="admin-content">
        <nav className="admin-nav" aria-label="Administração">
          <NavLink to="/admin" end><Warehouse size={17} aria-hidden="true" /> Unidades</NavLink>
          <NavLink to="/admin/transferencias"><ArrowLeftRight size={17} aria-hidden="true" /> Transferências</NavLink>
          <NavLink to="/admin/historico"><History size={17} aria-hidden="true" /> Histórico</NavLink>
        </nav>
        <Outlet />
      </main>
    </div>
  )
}
