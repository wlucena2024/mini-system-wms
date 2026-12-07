import { lazy, Suspense, useEffect } from 'react'
import { Navigate, Route, Routes, useLocation } from 'react-router-dom'
import { useAuth } from './auth/AuthContext'
import { slugDaPagina, urlDaUnidade } from './auth/rotaUnidade'
import { RequireAuth } from './auth/RequireAuth'
import {
  ROTA_COLETOR_RECEBIMENTO, ROTA_LOGIN_COLETOR, ROTA_PORTAL_COLETOR, ROTAS_COLETORES_SAIDA,
} from './auth/permissoesTelas'
import { AdminLayout } from './components/AdminLayout'
import { ColetorInicio, ColetorLayout } from './components/ColetorLayout'
import { Layout } from './components/Layout'
import { Spinner } from './components/Spinner'
import { AdminArmazensPage } from './pages/AdminArmazensPage'
import { AdminVisaoGeralPage } from './pages/AdminVisaoGeralPage'
import { AdminLoginPage } from './pages/AdminLoginPage'
import { AdminHistoricoPage } from './pages/AdminHistoricoPage'
import { AdminLicencasPage } from './pages/AdminLicencasPage'
import { AdminUsuariosPage, UsuariosOperacionaisPage } from './pages/AdminUsuariosPage'
import { AlterarSenhaPage } from './pages/AlterarSenhaPage'
import { AgendaDocasPage } from './pages/AgendaDocasPage'
import { CentralAlertasPage } from './pages/CentralAlertasPage'
import { DadosMestresPage } from './pages/DadosMestresPage'
import { DashboardPage } from './pages/DashboardPage'
import { DashboardEstoquePage } from './pages/DashboardEstoquePage'
import { DashboardFinanceiroPage } from './pages/DashboardFinanceiroPage'
import { DashboardMetasPage } from './pages/DashboardMetasPage'
import { DashboardOperacionalPage } from './pages/DashboardOperacionalPage'
import { DemonstracaoPage } from './pages/DemonstracaoPage'
import { LotesEstoquePage } from './pages/LotesEstoquePage'
import { RastreabilidadeLotesPage } from './pages/RastreabilidadeLotesPage'
import { EnderecamentoPage } from './pages/EnderecamentoPage'
import { FilaOperacionalPage } from './pages/FilaOperacionalPage'
import { RetornosEstoquePage } from './pages/RetornosEstoquePage'
import { TransferenciasPage } from './pages/TransferenciasPage'
import { AdminVinculosTransferenciaPage } from './pages/AdminVinculosTransferenciaPage'
import { CargasPage } from './pages/CargasPage'
import { EstoquePage } from './pages/EstoquePage'
import { CiclosInventarioPage } from './pages/CiclosInventarioPage'
import { ReposicaoEstoquePage } from './pages/ReposicaoEstoquePage'
import { InventarioPage } from './pages/InventarioPage'
import { EstrategiasPage } from './pages/EstrategiasPage'
import { ConfiguracoesIntegracaoPage, LogsIntegracaoPage } from './pages/IntegracoesPage'
import { ExpedicoesPage } from './pages/ExpedicoesPage'
import { LoginPage } from './pages/LoginPage'
import { HomePage } from './pages/HomePage'
import { MovimentacoesPage } from './pages/MovimentacoesPage'
import { MenuUnidadePage } from './pages/MenuUnidadePage'
import { PedidosPage } from './pages/PedidosPage'
import { PortalClientePage } from './pages/PortalClientePage'
import { ProdutosPage } from './pages/ProdutosPage'
import { PrevisoesRecebimentoPage } from './pages/PrevisoesRecebimentoPage'
import { RecebimentosPage } from './pages/RecebimentosPage'
import { ColetorRecebimentoPage } from './pages/ColetorRecebimentoPage'
import { ColetorInventarioPage } from './pages/ColetorInventarioPage'
import { ArmazenagemPage } from './pages/ArmazenagemPage'
import { ReposicaoInternaPage } from './pages/ReposicaoInternaPage'
import { OndasSeparacaoPage } from './pages/OndasSeparacaoPage'
import { ConciliacaoEstoquePage } from './pages/ConciliacaoEstoquePage'
import { ColetorSaidaPage } from './pages/ColetorSaidaPage'
import { CheckoutPage } from './pages/CheckoutPage'
import { ColetorLoginPage } from './pages/ColetorLoginPage'
import { UnidadesPage } from './pages/UnidadesPage'
import './styles/auth-admin.css'
import './styles/admin-workspace.css'
import './styles/licencas.css'
import './styles/dashboard-alertas.css'

const DocumentacaoIntegracaoPage = lazy(() => import('./pages/DocumentacaoIntegracaoPage'))

function RedirecionarColetor({ destino }: { destino: string }) {
  const { search } = useLocation()
  return <Navigate to={{ pathname: destino, search }} replace />
}

export function App() {
  const { usuario } = useAuth()
  const { pathname, search, hash } = useLocation()
  const global = pathname === '/admin' || pathname.startsWith('/admin/')
  const naTelaDeLogin = pathname === '/login' || pathname === ROTA_LOGIN_COLETOR
  const canonica = !slugDaPagina && usuario?.armazemSlug && !global && !naTelaDeLogin
    ? urlDaUnidade(usuario.armazemSlug, pathname + search + hash) : null

  useEffect(() => {
    if (canonica) window.location.replace(canonica)
  }, [canonica])

  if (canonica) return <Spinner label="Abrindo a unidade…" />
  return (
    <Routes>
      {/* Públicas */}
      <Route index element={<HomePage />} />
      <Route path="/login" element={<LoginPage />} />
      <Route path="/portal-cliente" element={<PortalClientePage />} />
      {!slugDaPagina && <Route path="/admin/login" element={<AdminLoginPage />} />}
      <Route path={ROTA_LOGIN_COLETOR} element={<ColetorLoginPage />} />
      <Route path="/recebimentos/coletor" element={<RedirecionarColetor destino={ROTA_COLETOR_RECEBIMENTO} />} />
      <Route path="/expedicoes/coletor/separacao" element={<RedirecionarColetor destino={ROTAS_COLETORES_SAIDA.separacao} />} />
      <Route path="/expedicoes/coletor/expedicao" element={<RedirecionarColetor destino={ROTAS_COLETORES_SAIDA.expedicao} />} />

      {/* Área do administrador geral (somente MASTER) */}
      {!slugDaPagina && <Route path="/admin" element={<RequireAuth area="admin" />}>
        <Route element={<AdminLayout />}>
          <Route index element={<AdminVisaoGeralPage />} />
          <Route path="unidades" element={<AdminArmazensPage />} />
          <Route path="historico" element={<AdminHistoricoPage />} />
          <Route path="transferencias" element={<AdminVinculosTransferenciaPage />} />
          <Route path="unidades/:id/usuarios" element={<AdminUsuariosPage />} />
          <Route path="licencas" element={<AdminLicencasPage />} />
        </Route>
      </Route>}

      <Route element={<RequireAuth area="armazem" rotaLogin={ROTA_LOGIN_COLETOR} />}>
        <Route path={ROTA_PORTAL_COLETOR} element={<ColetorLayout />}>
          <Route index element={<ColetorInicio />} />
          <Route path="recebimento" element={<ColetorRecebimentoPage />} />
          <Route path="inventario" element={<ColetorInventarioPage />} />
          <Route path="armazenagem" element={<ArmazenagemPage coletor />} />
          <Route path="reposicao-interna" element={<ReposicaoInternaPage coletor />} />
          <Route path="ondas" element={<OndasSeparacaoPage coletor />} />
          <Route path="carregamento" element={<CargasPage coletor />} />
          <Route path="separacao" element={<ColetorSaidaPage etapa="separacao" />} />
          <Route path="checkout" element={<CheckoutPage />} />
          <Route path="expedicao" element={<ColetorSaidaPage etapa="expedicao" />} />
        </Route>
      </Route>

      {/* Área operacional (supervisor e operadores do armazém/loja) */}
      <Route element={<RequireAuth area="armazem" />}>
        <Route path="alterar-senha" element={<AlterarSenhaPage />} />
        <Route element={<Layout />}>
          <Route path="dashboard">
            <Route index element={<Navigate to="pedidos" replace />} />
            <Route path="pedidos" element={<DashboardPage />} />
            <Route path="financeiro" element={<DashboardFinanceiroPage />} />
            <Route path="estoque" element={<DashboardEstoquePage />} />
            <Route path="operacional" element={<DashboardOperacionalPage />} />
            <Route path="metas" element={<DashboardMetasPage />} />
          </Route>
          <Route path="alertas" element={<CentralAlertasPage />} />
          <Route path="agenda-docas" element={<AgendaDocasPage />} />
          <Route path="demonstracao" element={<DemonstracaoPage />} />
          <Route path="unidades" element={<UnidadesPage />} />
          <Route path="produtos" element={<ProdutosPage />} />
          <Route path="estoque" element={<EstoquePage />} />
          <Route path="estoque/lotes" element={<LotesEstoquePage />} />
          <Route path="estoque/lotes/rastreabilidade" element={<RastreabilidadeLotesPage />} />
          <Route path="estoque/enderecos" element={<EnderecamentoPage />} />
          <Route path="estoque/armazenagem" element={<ArmazenagemPage />} />
          <Route path="estoque/reposicao-interna" element={<ReposicaoInternaPage />} />
          <Route path="estoque/conciliacao" element={<ConciliacaoEstoquePage />} />
          <Route path="estoque/retornos" element={<RetornosEstoquePage />} />
          <Route path="estoque/transferencias" element={<TransferenciasPage />} />
          <Route path="estoque/inventario" element={<InventarioPage />} />
          <Route path="estoque/inventario/ciclos" element={<CiclosInventarioPage />} />
          <Route path="estoque/reposicao" element={<ReposicaoEstoquePage />} />
          <Route path="movimentacoes" element={<MovimentacoesPage />} />
          <Route path="recebimentos" element={<RecebimentosPage />} />
          <Route path="recebimentos/previsoes" element={<PrevisoesRecebimentoPage />} />
          <Route path="pedidos" element={<PedidosPage />} />
          <Route path="pedidos/reservas" element={<PedidosPage somenteReservas />} />
          <Route path="fila-operacional" element={<FilaOperacionalPage />} />
          <Route path="fila-operacional/ondas" element={<OndasSeparacaoPage />} />
          <Route path="expedicoes" element={<ExpedicoesPage />} />
          <Route path="cargas" element={<CargasPage />} />
          <Route path="estrategias" element={<EstrategiasPage />} />
          <Route path="configuracoes/dados-mestres/clientes" element={<DadosMestresPage key="clientes" papel="CLIENTE" />} />
          <Route path="configuracoes/dados-mestres/fornecedores" element={<DadosMestresPage key="fornecedores" papel="FORNECEDOR" />} />
          <Route path="configuracoes/dados-mestres/transportadoras" element={<DadosMestresPage key="transportadoras" papel="TRANSPORTADORA" />} />
          <Route path="configuracoes/usuarios" element={<UsuariosOperacionaisPage />} />
          <Route path="configuracoes/menus" element={<MenuUnidadePage />} />
          <Route path="configuracoes/integracoes" element={<ConfiguracoesIntegracaoPage />} />
          <Route path="configuracoes/integracoes/logs" element={<LogsIntegracaoPage />} />
          <Route path="configuracoes/integracoes/documentacao" element={
            <Suspense fallback={<Spinner label="Carregando documentação da API…" />}><DocumentacaoIntegracaoPage /></Suspense>
          } />
        </Route>
      </Route>

      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
