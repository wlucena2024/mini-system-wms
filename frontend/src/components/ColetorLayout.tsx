import { ArrowRight, ClipboardCheck, LayoutDashboard, LogOut, PackageCheck, PackagePlus, ScanBarcode, Truck } from 'lucide-react'
import { Link, NavLink, Outlet, useLocation, useOutletContext } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import {
  podeAcessarRota, ROTA_COLETOR_RECEBIMENTO, ROTA_PORTAL_COLETOR, ROTAS_COLETORES_SAIDA, temPermissaoTela,
} from '../auth/permissoesTelas'
import { useStatusColetoresSaida } from '../hooks/useExpedicoes'
import { useStatusColetor } from '../hooks/useRecebimentos'
import { Button } from './Button'
import { EmptyState } from './EmptyState'
import { ErrorState } from './ErrorState'
import { Spinner } from './Spinner'
import '../styles/coletor-portal.css'

const OPERACOES = [
  {
    rota: ROTA_COLETOR_RECEBIMENTO, nome: 'Recebimento', icone: PackageCheck,
    descricao: 'Confira os itens de uma nota fiscal.',
  },
  {
    rota: ROTAS_COLETORES_SAIDA.separacao, nome: 'Separação', icone: ClipboardCheck,
    descricao: 'Confira os produtos de um pedido.',
  },
  {
    rota: ROTAS_COLETORES_SAIDA.checkout, nome: 'Checkout', icone: PackagePlus,
    descricao: 'Monte os volumes e imprima as etiquetas.',
  },
  {
    rota: ROTAS_COLETORES_SAIDA.expedicao, nome: 'Expedição', icone: Truck,
    descricao: 'Confirme a conferência de saída.',
  },
] as const

interface PortalContext {
  disponiveis: (typeof OPERACOES)[number][]
  podeOperar: boolean
  carregando: boolean
  falhou: boolean
  tentarNovamente: () => void
}

export function ColetorLayout() {
  const { usuario, sair } = useAuth()
  const { pathname } = useLocation()
  const podeReceber = temPermissaoTela(usuario, 'RECEBIMENTOS')
  const podeExpedir = temPermissaoTela(usuario, 'EXPEDICOES')
  const recebimento = useStatusColetor(podeReceber)
  const saida = useStatusColetoresSaida(podeExpedir)
  const disponiveis = OPERACOES.filter(({ rota }) => {
    if (rota === ROTA_COLETOR_RECEBIMENTO) return podeReceber && recebimento.data?.ativo
    if (rota === ROTAS_COLETORES_SAIDA.checkout) return podeExpedir && saida.data?.checkoutDisponivel
    return podeExpedir && saida.data?.ativo
  })
  const inicio = pathname.replace(/\/+$/, '') === ROTA_PORTAL_COLETOR
  const permitido = inicio || podeAcessarRota(usuario, pathname)
  const contexto: PortalContext = {
    disponiveis,
    podeOperar: podeReceber || podeExpedir,
    carregando: (podeReceber && recebimento.isLoading) || (podeExpedir && saida.isLoading),
    falhou: (podeReceber && recebimento.isError) || (podeExpedir && saida.isError),
    tentarNovamente: () => {
      if (podeReceber && recebimento.isError) void recebimento.refetch()
      if (podeExpedir && saida.isError) void saida.refetch()
    },
  }

  return (
    <div className="coletor-portal">
      <header className="coletor-portal__cabecalho">
        <div className="coletor-portal__topo">
          <Link to={ROTA_PORTAL_COLETOR} className="coletor-portal__marca">
            <span className="brand-mark"><ScanBarcode size={22} aria-hidden="true" /></span>
            <span><strong>PonteWMS</strong><small>Coletor</small></span>
          </Link>
          <div className="coletor-portal__controles">
            <Link className="coletor-portal__painel" to="/">
              <LayoutDashboard size={17} aria-hidden="true" /> Painel
            </Link>
            <Button variant="ghost" className="coletor-portal__sair" onClick={() => sair()}
                iconLeft={<LogOut size={17} aria-hidden="true" />}>Sair</Button>
          </div>
          {usuario?.armazemNome && <p className="coletor-portal__unidade">{usuario.armazemNome}</p>}
        </div>
      </header>
      <main className="coletor-portal__conteudo">
        {!inicio && disponiveis.length > 0 && (
          <nav className="coletor-portal__operacoes" aria-label="Operações do coletor">
            {disponiveis.map(({ rota, nome, icone: Icone }) => (
              <NavLink key={rota} to={rota} end>
                <Icone size={17} aria-hidden="true" /> {nome}
              </NavLink>
            ))}
          </nav>
        )}
        {permitido ? <Outlet context={contexto} /> : (
          <EmptyState title="Acesso restrito" message="Seu usuário não tem permissão para acessar esta operação." />
        )}
      </main>
    </div>
  )
}

export function ColetorInicio() {
  const { disponiveis, podeOperar, carregando, falhou, tentarNovamente } = useOutletContext<PortalContext>()
  return (
    <section className="page">
      <h1 className="page__title">Escolha uma operação</h1>
      {!podeOperar && <EmptyState title="Nenhum coletor liberado" message="Peça ao supervisor para liberar as operações do seu usuário." />}
      {carregando && <Spinner label="Carregando operações..." />}
      {falhou && <ErrorState message="Não foi possível consultar os coletores da unidade." onRetry={tentarNovamente} />}
      {podeOperar && !carregando && !falhou && disponiveis.length === 0 && (
        <EmptyState title="Coletores desativados" message="A ativação da loja fica em Configurações › Setup técnico › Estratégias." />
      )}
      {disponiveis.length > 0 && (
        <div className="coletor-portal__cartoes">
          {disponiveis.map(({ rota, nome, icone: Icone, descricao }) => (
            <Link className="coletor-portal__cartao" to={rota} key={rota}>
              <span className="coletor-portal__icone"><Icone size={22} aria-hidden="true" /></span>
              <span><strong>{nome}</strong><small>{descricao}</small></span>
              <ArrowRight size={18} aria-hidden="true" />
            </Link>
          ))}
        </div>
      )}
    </section>
  )
}
