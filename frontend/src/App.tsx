import { Navigate, Route, Routes } from 'react-router-dom'
import { RequireAuth } from './auth/RequireAuth'
import { AdminLayout } from './components/AdminLayout'
import { Layout } from './components/Layout'
import { AdminArmazensPage } from './pages/AdminArmazensPage'
import { AdminLoginPage } from './pages/AdminLoginPage'
import { AdminHistoricoPage } from './pages/AdminHistoricoPage'
import { AdminUsuariosPage, UsuariosOperacionaisPage } from './pages/AdminUsuariosPage'
import { AlterarSenhaPage } from './pages/AlterarSenhaPage'
import { CentralAlertasPage } from './pages/CentralAlertasPage'
import { DashboardPage } from './pages/DashboardPage'
import { EstoquePage } from './pages/EstoquePage'
import { EstrategiasPage } from './pages/EstrategiasPage'
import { ExpedicoesPage } from './pages/ExpedicoesPage'
import { LoginPage } from './pages/LoginPage'
import { MovimentacoesPage } from './pages/MovimentacoesPage'
import { PedidosPage } from './pages/PedidosPage'
import { ProdutosPage } from './pages/ProdutosPage'
import { RecebimentosPage } from './pages/RecebimentosPage'
import { ColetorRecebimentoPage } from './pages/ColetorRecebimentoPage'
import { ColetorSaidaPage } from './pages/ColetorSaidaPage'
import { UnidadesPage } from './pages/UnidadesPage'
import './styles/auth-admin.css'
import './styles/dashboard-alertas.css'

export function App() {
  return (
    <Routes>
      {/* Públicas */}
      <Route path="/login" element={<LoginPage />} />
      <Route path="/admin/login" element={<AdminLoginPage />} />

      {/* Área do administrador geral (somente MASTER) */}
      <Route path="/admin" element={<RequireAuth area="admin" />}>
        <Route element={<AdminLayout />}>
          <Route index element={<AdminArmazensPage />} />
          <Route path="historico" element={<AdminHistoricoPage />} />
          <Route path="unidades/:id/usuarios" element={<AdminUsuariosPage />} />
        </Route>
      </Route>

      {/* Área operacional (supervisor e operadores do armazém/loja) */}
      <Route element={<RequireAuth area="armazem" />}>
        <Route path="alterar-senha" element={<AlterarSenhaPage />} />
        <Route element={<Layout />}>
          <Route index element={<DashboardPage />} />
          <Route path="alertas" element={<CentralAlertasPage />} />
          <Route path="unidades" element={<UnidadesPage />} />
          <Route path="produtos" element={<ProdutosPage />} />
          <Route path="estoque" element={<EstoquePage />} />
          <Route path="movimentacoes" element={<MovimentacoesPage />} />
          <Route path="recebimentos" element={<RecebimentosPage />} />
          <Route path="recebimentos/coletor" element={<ColetorRecebimentoPage />} />
          <Route path="pedidos" element={<PedidosPage />} />
          <Route path="pedidos/reservas" element={<PedidosPage somenteReservas />} />
          <Route path="expedicoes" element={<ExpedicoesPage />} />
          <Route path="expedicoes/coletor/separacao" element={<ColetorSaidaPage etapa="separacao" />} />
          <Route path="expedicoes/coletor/expedicao" element={<ColetorSaidaPage etapa="expedicao" />} />
          <Route path="estrategias" element={<EstrategiasPage />} />
          <Route path="configuracoes/usuarios" element={<UsuariosOperacionaisPage />} />
        </Route>
      </Route>

      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
