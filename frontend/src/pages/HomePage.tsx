import { ArrowDown, ArrowRight, Boxes, ClipboardList, Download, LogOut, MapPin, ScanBarcode, Truck, Warehouse } from 'lucide-react'
import { Link, Navigate } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { podeAcessarRota, primeiraRota, ROTA_PORTAL_COLETOR } from '../auth/permissoesTelas'
import armazem from '../assets/home-armazem.jpg'
import { AlternarTema } from '../components/AlternarTema'
import '../styles/home.css'

const modulos = [
  { nome: 'Recebimento', texto: 'Confira mercadorias e acompanhe as entradas.', to: '/recebimentos', Icon: Download },
  { nome: 'Estoque', texto: 'Consulte saldos, endereços, lotes e validades.', to: '/estoque', Icon: Boxes },
  { nome: 'Pedidos', texto: 'Acompanhe reservas e o andamento dos pedidos.', to: '/pedidos', Icon: ClipboardList },
  { nome: 'Expedição', texto: 'Organize saídas, volumes e cargas.', to: '/expedicoes', Icon: Truck },
] as const

export function HomePage() {
  const { usuario, sair } = useAuth()

  if (usuario?.trocaSenhaObrigatoria) return <Navigate to="/alterar-senha" replace state={{ from: '/' }} />

  const master = usuario?.perfil === 'MASTER'
  const inicio = master ? '/admin' : primeiraRota(usuario)
  const disponiveis = modulos.filter(({ to }) => !usuario || podeAcessarRota(usuario, to))
  const coletor = !usuario || podeAcessarRota(usuario, '/recebimentos') || podeAcessarRota(usuario, '/expedicoes')

  return (
    <div className="home">
      <div className="home__stage">
        <header className="home__bar home__container">
          <Link to="/" className="home__brand" aria-label="PonteWMS, início">
            <span className="brand-mark"><Warehouse size={22} aria-hidden="true" /></span>
            <span>Ponte<b>WMS</b></span>
          </Link>
          <nav className="home__nav" aria-label="Navegação inicial">
            {disponiveis.length > 0 && <a className="home__nav-modules" href="#modulos">Módulos</a>}
            {coletor && <Link to={ROTA_PORTAL_COLETOR}><ScanBarcode size={18} aria-hidden="true" /> Coletor</Link>}
            <AlternarTema />
            {usuario
              ? <button type="button" className="home__nav-button" onClick={() => sair()}><LogOut size={17} aria-hidden="true" /> Sair</button>
              : <Link className="home__nav-button" to="/login">Entrar <ArrowRight size={16} aria-hidden="true" /></Link>}
          </nav>
        </header>

        <main className="home__container" id="inicio">
          <section className="home__hero" aria-labelledby="home-titulo">
            <div className="home__image" aria-hidden="true">
              <img src={armazem} alt="" fetchPriority="high" />
            </div>
            <div className="home__copy">
              <p className="home__context">
                {usuario?.armazemNome
                  ? <><MapPin size={17} aria-hidden="true" /> {usuario.armazemNome}</>
                  : 'Gestão de armazéns e lojas'}
              </p>
              <h1 id="home-titulo">Do recebimento <span>à expedição.</span></h1>
              <p className="home__intro">Acompanhe pedidos, estoque e movimentações da sua unidade em um só lugar.</p>
              <div className="home__actions">
                {(inicio || !usuario) && <Link className="home__primary" to={inicio ?? '/login'}>
                  {master ? 'Abrir administração' : 'Acessar operação'} <ArrowRight size={20} aria-hidden="true" />
                </Link>}
                {disponiveis.length > 0 && <a className="home__browse" href="#modulos">
                  Ver módulos <ArrowDown size={17} aria-hidden="true" />
                </a>}
              </div>
              {usuario && !inicio && <p className="home__intro" role="status">
                Peça ao supervisor para liberar as telas da sua operação.
              </p>}
            </div>
          </section>

          {disponiveis.length > 0 && <section className="home__modules" id="modulos" aria-labelledby="home-modulos">
            <h2 id="home-modulos">{usuario ? 'Atalhos da operação' : 'Módulos da operação'}</h2>
            <ul className="home__grid">
              {disponiveis.map(({ nome, texto, to, Icon }) => (
                <li key={to}>
                  <Link className="home__module" to={to}>
                    <span className="home__module-icon"><Icon size={23} aria-hidden="true" /></span>
                    <ArrowRight className="home__module-arrow" size={20} aria-hidden="true" />
                    <h3>{nome}</h3>
                    <p>{texto}</p>
                  </Link>
                </li>
              ))}
            </ul>
          </section>}
        </main>
      </div>
    </div>
  )
}

