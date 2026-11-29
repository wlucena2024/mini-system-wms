import { LogOut, Warehouse } from 'lucide-react'
import { Outlet } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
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
          <span>{usuario?.nome}</span>
          <Button
            variant="secondary"
            size="sm"
            iconLeft={<LogOut size={16} aria-hidden="true" />}
            onClick={() => sair()}
          >
            Sair
          </Button>
        </div>
      </header>
      <main className="admin-content">
        <Outlet />
      </main>
    </div>
  )
}
