const propostas = {
  central: '01 · Central de operações',
  fluxo: '02 · Fluxo de trabalho',
  mesa: '03 · Mesa de operação',
  supervisao: '04 · Visão de supervisão',
  noturno: '05 · Modo noturno',
}

const modulos = {
  painel: { nome: 'Visão geral', icone: 'dashboard' },
  pedidos: { nome: 'Pedidos', icone: 'package' },
  recebimentos: { nome: 'Recebimentos', icone: 'inbox' },
  estoque: { nome: 'Estoque', icone: 'boxes' },
  expedicao: { nome: 'Expedição', icone: 'truck' },
}

const etapas = {
  separacao: { nome: 'Em separação', icone: 'layers', tom: 'azul' },
  conferencia: { nome: 'Em conferência', icone: 'search', tom: 'laranja' },
  expedidos: { nome: 'Expedidos', icone: 'truck', tom: 'verde' },
}

const periodos = {
  hoje: {
    nome: 'Hoje', contexto: '6 de dezembro · turno da manhã',
    rotulos: ['06h', '07h', '08h', '09h', '10h', '11h'],
    recebidos: [19, 26, 37, 57, 48, 61], enviados: [11, 15, 24, 37, 28, 31],
    escala: 80, conferencia: 38, alertas: 7, prazo: 96,
  },
  semana: {
    nome: 'Últimos 7 dias', contexto: '30 de novembro a 6 de dezembro',
    rotulos: ['30/11', '01/12', '02/12', '03/12', '04/12', '05/12', '06/12'],
    recebidos: [184, 222, 265, 196, 243, 278, 248], enviados: [144, 170, 204, 154, 193, 204, 146],
    escala: 320, conferencia: 142, alertas: 19, prazo: 94,
  },
}

const pedidos = [
  { id: 'PED-10482', nome: 'Casa Nativa', itens: '12 itens', status: 'conferencia', data: '11:24', local: 'Bancada 02', prioridade: true },
  { id: 'PED-10481', nome: 'Mercado Horizonte', itens: '8 itens', status: 'separacao', data: '11:18', local: 'Corredor A', prioridade: false },
  { id: 'PED-10480', nome: 'Viva Distribuição', itens: '24 itens', status: 'expedidos', data: '11:07', local: 'Doca 03', prioridade: false },
  { id: 'PED-10479', nome: 'Orla Varejo', itens: '6 itens', status: 'separacao', data: '10:52', local: 'Corredor C', prioridade: true },
  { id: 'PED-10478', nome: 'Comercial Arco', itens: '16 itens', status: 'conferencia', data: '10:40', local: 'Bancada 01', prioridade: false },
  { id: 'PED-10477', nome: 'Empório Sul', itens: '11 itens', status: 'expedidos', data: '10:36', local: 'Doca 01', prioridade: false },
  { id: 'PED-10421', nome: 'Central do Lar', itens: '32 itens', status: 'expedidos', data: '05/12', local: 'Doca 02', prioridade: false, anterior: true },
  { id: 'PED-10398', nome: 'Litoral Atacado', itens: '18 itens', status: 'expedidos', data: '04/12', local: 'Doca 03', prioridade: false, anterior: true },
]

const alertas = [
  { nome: 'Pedido perto do prazo', detalhe: 'PED-10482 · Casa Nativa', quando: '11:24', icone: 'timer', tom: 'laranja', pedido: 'PED-10482' },
  { nome: 'Reposição pendente', detalhe: 'SKU-02034 · Corredor A', quando: '11:16', icone: 'boxes', tom: 'amarelo', modulo: 'estoque' },
  { nome: 'Carga pronta para coleta', detalhe: 'CG-00518 · Doca 03', quando: '11:07', icone: 'truck', tom: 'azul', modulo: 'expedicao' },
]

const registros = {
  recebimentos: {
    titulo: 'Recebimentos', descricao: 'Acompanhe a entrada de mercadorias e a conferência na doca.',
    coluna: 'Fornecedor', detalhe: 'Volumes',
    linhas: [
      ['REC-00682', 'Distribuidora Álamo', '32 volumes', 'Em conferência', 'laranja', 'Doca 01'],
      ['REC-00681', 'Vale Suprimentos', '18 volumes', 'Previsto', 'azul', 'Doca 02'],
      ['REC-00680', 'Indústria Matriz', '24 volumes', 'Concluído', 'verde', 'Doca 01'],
    ],
  },
  estoque: {
    titulo: 'Estoque', descricao: 'Consulte saldos, endereços e necessidades de reposição da unidade.',
    coluna: 'Produto', detalhe: 'Saldo disponível',
    linhas: [
      ['SKU-02034', 'Caixa organizadora 18 L', '8 unidades', 'Reposição pendente', 'laranja', 'A-02-03'],
      ['SKU-02031', 'Caixa plástica dobrável', '136 unidades', 'Disponível', 'verde', 'C-01-01'],
      ['SKU-02012', 'Envelope de segurança', '248 unidades', 'Disponível', 'verde', 'B-04-02'],
    ],
  },
  expedicao: {
    titulo: 'Expedição', descricao: 'Acompanhe as cargas, a conferência de volumes e as coletas do turno.',
    coluna: 'Transportadora', detalhe: 'Volumes',
    linhas: [
      ['CG-00518', 'Expresso Atlântico', '18 / 18 volumes', 'Pronta para coleta', 'verde', 'Doca 03'],
      ['CG-00517', 'Logística Via Sul', '10 / 16 volumes', 'Em conferência', 'laranja', 'Doca 01'],
      ['CG-00516', 'Rota Nordeste', '14 / 14 volumes', 'Em trânsito', 'azul', 'Doca 02'],
    ],
  },
}

const layout = document.body.dataset.layout
const miniatura = new URLSearchParams(location.search).has('miniatura')
const app = document.getElementById('app')
const numero = new Intl.NumberFormat('pt-BR')
const estado = { pagina: 'painel', periodo: 'hoje', filtro: 'todos', busca: '', menu: false }
const icone = (nome) => icones[nome]
const soma = (valores) => valores.reduce((total, valor) => total + valor, 0)
const periodo = () => periodos[estado.periodo]
const textoSeguro = (texto) => texto.replace(/[&<>"']/g, (letra) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[letra])

document.body.classList.toggle('miniatura', miniatura)

function marca() {
  return `<button class="marca" type="button" data-pagina="painel" aria-label="PonteWMS, visão geral">
    <span class="marca__simbolo">${icone('warehouse')}</span><span class="marca__nome">Ponte<strong>WMS</strong></span>
  </button>`
}

function navegacao() {
  return `<nav class="nav" id="menu-operacao" aria-label="Módulos do sistema">
    ${Object.entries(modulos).map(([chave, modulo]) => `<button type="button" data-pagina="${chave}"
      aria-label="${modulo.nome}" title="${modulo.nome}" ${estado.pagina === chave ? 'aria-current="page"' : ''}>
      ${icone(modulo.icone)}<span>${modulo.nome}</span></button>`).join('')}
    </nav>`
}

function moldura(conteudo) {
  return `<div class="barra-preview">
    <a href="index.html">${icone('left')}<span>Galeria</span></a>
    <span class="barra-preview__nome">${propostas[layout]}</span><span class="barra-preview__dados">Dados fictícios</span>
  </div>
  <div class="shell${estado.menu ? ' shell--menu' : ''}">
    <header class="cabecalho">
      <button class="botao-icone alternar-menu" type="button" data-acao="menu" aria-label="Menu de módulos" aria-controls="menu-operacao" aria-expanded="${estado.menu}">${icone(estado.menu ? 'close' : 'menu')}</button>
      ${marca()}
      <div class="cabecalho__unidade">${icone('building')}<span>CD João Pessoa</span></div>
      <div class="cabecalho__acoes">
        <button type="button" class="botao-icone sino" data-acao="alertas" aria-label="Abrir alertas">${icone('bell')}<i></i></button>
        <span class="avatar" title="Marina Costa · Supervisora" aria-label="Marina Costa, supervisora">MC</span>
      </div>
    </header>
    <aside class="sidebar" aria-label="Navegação do PonteWMS">
      ${navegacao()}
      <div class="sidebar__unidade">${icone('pin')}<div><strong>CD João Pessoa</strong><small>Armazém</small></div></div>
    </aside>
    <main id="conteudo" class="conteudo">${conteudo}</main>
  </div>`
}

function seletorPeriodo() {
  return `<label class="periodo">${icone('calendar')}<span class="sr-only">Período</span>
    <select id="periodo">${Object.entries(periodos).map(([id, p]) => `<option value="${id}" ${estado.periodo === id ? 'selected' : ''}>${p.nome}</option>`).join('')}</select>
    ${icone('chevron')}</label>`
}

function cabecalhoPainel() {
  return `<div class="introducao"><div><p class="contexto">${periodo().contexto}</p><h1 tabindex="-1">Painel operacional</h1></div>
    <div class="acoes">${seletorPeriodo()}<button type="button" class="botao botao--primario" data-pagina="pedidos" data-filtro="todos">${icone('package')} Ver pedidos</button></div></div>`
}

function indicadores() {
  const p = periodo()
  const total = soma(p.recebidos)
  const expedidos = soma(p.enviados)
  return [
    { rotulo: 'Pedidos recebidos', valor: total, detalhe: p.nome, icone: 'package', tom: 'azul', filtro: 'todos' },
    { rotulo: etapas.separacao.nome, valor: total - expedidos - p.conferencia, detalhe: 'Aguardam conclusão', icone: 'layers', tom: 'azul', filtro: 'separacao' },
    { rotulo: etapas.conferencia.nome, valor: p.conferencia, detalhe: 'Aguardam conferência', icone: 'search', tom: 'laranja', filtro: 'conferencia' },
    { rotulo: etapas.expedidos.nome, valor: expedidos, detalhe: 'Saíram da unidade', icone: 'truck', tom: 'verde', filtro: 'expedidos' },
  ]
}

function kpis() {
  return `<section class="kpis" aria-label="Indicadores de pedidos">${indicadores().map((kpi) => `
    <button type="button" class="kpi" data-pagina="pedidos" data-filtro="${kpi.filtro}">
      <span class="kpi__icone tom-${kpi.tom}">${icone(kpi.icone)}</span>
      <span class="kpi__rotulo">${kpi.rotulo}</span><strong>${numero.format(kpi.valor)}</strong>
      <small>${kpi.detalhe}</small><span class="kpi__seta">${icone('upRight')}</span>
    </button>`).join('')}</section>`
}

function grafico() {
  const p = periodo()
  const linhas = [1, .75, .5, .25, 0].map((passo) => `<span>${Math.round(p.escala * passo)}</span>`).join('')
  return `<section class="card grafico" aria-labelledby="titulo-grafico">
    <header class="card__cabecalho"><div><h2 id="titulo-grafico">Movimentação de pedidos</h2><p>Recebidos e expedidos no período</p></div>
      <div class="legenda"><span><i class="legenda__entrada"></i>Recebidos</span><span><i class="legenda__saida"></i>Expedidos</span></div></header>
    <div class="grafico__area" role="img" aria-label="Gráfico de pedidos recebidos e expedidos. ${p.rotulos.map((rotulo, i) => `${rotulo}, ${p.recebidos[i]} recebidos e ${p.enviados[i]} expedidos`).join('. ')}">
      <div class="grafico__eixo" aria-hidden="true">${linhas}</div>
      <div class="grafico__colunas" aria-hidden="true" style="--grupos:${p.rotulos.length}">
        ${p.rotulos.map((rotulo, i) => `<div class="grafico__coluna"><div class="grafico__pares">
           <span class="barra barra--entrada" title="${rotulo} · ${p.recebidos[i]} recebidos" style="--altura:${p.recebidos[i] / p.escala * 100}%"></span>
           <span class="barra barra--saida" title="${rotulo} · ${p.enviados[i]} expedidos" style="--altura:${p.enviados[i] / p.escala * 100}%"></span>
          </div><span class="grafico__legenda-x">${rotulo}</span></div>`).join('')}
      </div>
    </div>
  </section>`
}

function prioridades() {
  return `<section class="card prioridades"><header class="card__cabecalho"><div><h2>Prioridades do turno</h2><p>Ocorrências mais recentes</p></div>
    <button type="button" class="botao-icone" data-acao="alertas" aria-label="Ver alertas">${icone('upRight')}</button></header>
    <ul class="alertas">${alertas.map((alerta) => `<li><button type="button" ${alerta.pedido ? `data-pedido="${alerta.pedido}"` : `data-pagina="${alerta.modulo}"`}>
      <span class="alertas__icone tom-${alerta.tom}">${icone(alerta.icone)}</span><span><strong>${alerta.nome}</strong><small>${alerta.detalhe}</small></span><time>${alerta.quando}</time>
    </button></li>`).join('')}</ul></section>`
}

function cumprimento() {
  const { prazo, alertas: quantidade } = periodo()
  return `<section class="card cumprimento"><div class="cumprimento__medidor" style="--avance:${prazo}%" aria-hidden="true">${icone('route')}</div>
    <div><h2>Expedições no prazo</h2><strong>${prazo}%</strong><p>Meta da unidade de 95%</p></div>
    <button type="button" class="cumprimento__alertas" data-acao="alertas">${icone('bell')} ${quantidade} alertas no período ${icone('right')}</button>
  </section>`
}

function badge(status, tom) {
  return `<span class="badge tom-${tom}"><i></i>${status}</span>`
}

function pedidosDoPeriodo() {
  return estado.periodo === 'hoje' ? pedidos.filter((pedido) => !pedido.anterior) : pedidos
}

function tabelaPedidos(especifica) {
  const lista = pedidosDoPeriodo()
  const busca = estado.busca.trim().toLocaleLowerCase('pt-BR')
  const visiveis = especifica
    ? lista.filter((p) => (estado.filtro === 'todos' || p.status === estado.filtro) && `${p.id} ${p.nome}`.toLocaleLowerCase('pt-BR').includes(busca))
    : lista.slice(0, layout === 'mesa' ? 6 : 4)
  return `<section class="card pedidos"><header class="card__cabecalho"><div>
    <h2>${especifica ? 'Lista de pedidos' : 'Pedidos recentes'}</h2><p>${especifica ? `${visiveis.length} na amostra` : `Últimas atualizações · ${periodo().nome.toLowerCase()}`}</p></div>
    ${especifica ? '' : `<button type="button" class="botao botao--texto" data-pagina="pedidos" data-filtro="todos">Ver todos ${icone('right')}</button>`}</header>
    ${especifica ? filtrosPedidos() : ''}
    <div class="tabela-wrap"><table><thead><tr><th scope="col">Pedido / cliente</th><th scope="col">Itens</th><th scope="col">Status</th><th scope="col">Atualização</th></tr></thead>
      <tbody>${visiveis.map((p) => `<tr><td><button type="button" class="link-dados" data-pedido="${p.id}">${p.id}${p.prioridade ? '<i class="prioridade" title="Prioritário" aria-label="Prioritário"></i>' : ''}</button><small>${p.nome}</small></td>
        <td>${p.itens}</td><td>${badge(etapas[p.status].nome, etapas[p.status].tom)}</td><td>${p.data}</td></tr>`).join('') || '<tr><td colspan="4" class="vazio">Nenhum pedido encontrado.</td></tr>'}</tbody>
    </table></div></section>`
}

function filtrosPedidos() {
  return `<form class="filtros" id="filtros-pedidos">
    <label class="campo-busca">${icone('search')}<span class="sr-only">Buscar por pedido ou cliente</span><input name="busca" type="search" value="${textoSeguro(estado.busca)}" placeholder="Buscar pedido ou cliente"></label>
    <label class="periodo">${icone('list')}<span class="sr-only">Status do pedido</span><select id="filtro-pedidos"><option value="todos">Todos os status</option>${Object.entries(etapas).map(([id, e]) => `<option value="${id}" ${estado.filtro === id ? 'selected' : ''}>${e.nome}</option>`).join('')}</select>${icone('chevron')}</label>
    <button class="botao" type="submit">Buscar</button>
  </form>`
}

function fluxo() {
  const lista = pedidosDoPeriodo()
  return `<section class="fluxo" aria-labelledby="titulo-fluxo"><div class="fluxo__cabecalho"><div><h2 id="titulo-fluxo">Fila por etapa</h2><p>Pedidos recentes em cada etapa</p></div></div>
    <div class="colunas-fluxo">${indicadores().slice(1).map((kpi) => `<section class="coluna-fluxo"><header>
      <span class="tom-${kpi.tom} etapa-icone">${icone(kpi.icone)}</span><h3>${kpi.rotulo}</h3><strong>${numero.format(kpi.valor)}</strong></header>
      ${lista.filter((pedido) => pedido.status === kpi.filtro).slice(0, 2).map((pedido) => `<button type="button" class="tarefa" data-pedido="${pedido.id}">
        <span><strong>${pedido.id}</strong>${pedido.prioridade ? '<i class="prioridade" title="Prioritário" aria-label="Prioritário"></i>' : ''}<small>${pedido.nome}</small></span>
        <span class="tarefa__meta">${pedido.itens}<small>${pedido.data}</small></span>
      </button>`).join('')}
      <button class="botao botao--texto coluna-fluxo__link" type="button" data-pagina="pedidos" data-filtro="${kpi.filtro}">Ver a fila ${icone('right')}</button>
    </section>`).join('')}</div></section>`
}

function painel() {
  const introducao = cabecalhoPainel()
  if (layout === 'fluxo') return `<div class="hero-operacao">${introducao}${kpis()}</div>${fluxo()}<div class="grade-painel">${grafico()}${prioridades()}</div>`
  if (layout === 'mesa') return `${introducao}${kpis()}<div class="grade-painel">${tabelaPedidos(false)}<div class="pilha">${prioridades()}${cumprimento()}</div></div>${grafico()}`
  if (layout === 'supervisao') return `${introducao}<div class="grade-painel"><div class="pilha">${grafico()}${tabelaPedidos(false)}</div><div class="pilha">${kpis()}${cumprimento()}${prioridades()}</div></div>`
  if (layout === 'noturno') return `${introducao}${kpis()}<div class="grade-painel"><div class="pilha">${tabelaPedidos(false)}${cumprimento()}</div><div class="pilha">${grafico()}${prioridades()}</div></div>`
  return `${introducao}${kpis()}<div class="grade-painel">${grafico()}${prioridades()}</div>${tabelaPedidos(false)}`
}

function modulo() {
  const pedidosAtivo = estado.pagina === 'pedidos'
  const dados = registros[estado.pagina]
  const titulo = pedidosAtivo ? 'Pedidos' : dados.titulo
  const descricao = pedidosAtivo ? 'Consulte pedidos por cliente, código ou etapa da operação.' : dados.descricao
  const tabela = pedidosAtivo ? tabelaPedidos(true) : `<section class="card pedidos"><header class="card__cabecalho"><div><h2>Registros recentes</h2><p>${dados.linhas.length} na amostra</p></div></header>
    <div class="tabela-wrap"><table><thead><tr><th scope="col">${dados.coluna}</th><th scope="col">${dados.detalhe}</th><th scope="col">Status</th><th scope="col">Local</th></tr></thead>
    <tbody>${dados.linhas.map(([id, nome, quantidade, status, tom, local]) => `<tr><td><strong>${id}</strong><small>${nome}</small></td><td>${quantidade}</td><td>${badge(status, tom)}</td><td>${local}</td></tr>`).join('')}</tbody></table></div></section>`
  return `<div class="introducao introducao--modulo"><div><p class="contexto">${periodo().contexto}</p><h1 tabindex="-1">${titulo}</h1><p>${descricao}</p></div><div class="acoes">${pedidosAtivo ? seletorPeriodo() : ''}</div></div>${tabela}`
}

function renderizar(seletor) {
  app.innerHTML = moldura(estado.pagina === 'painel' ? painel() : modulo())
  document.title = `PonteWMS · ${propostas[layout]} · ${modulos[estado.pagina].nome}`
  if (seletor) app.querySelector(seletor)?.focus({ preventScroll: true })
}

function abrirDialogo(titulo, conteudo) {
  const dialogo = document.createElement('dialog')
  dialogo.className = 'dialogo'
  dialogo.setAttribute('aria-labelledby', 'dialogo-titulo')
  dialogo.innerHTML = `<header class="card__cabecalho"><h2 id="dialogo-titulo">${titulo}</h2><form method="dialog"><button class="botao-icone" type="submit" aria-label="Fechar">${icone('close')}</button></form></header>${conteudo}`
  dialogo.addEventListener('close', () => dialogo.remove())
  dialogo.addEventListener('click', (evento) => { if (evento.target === dialogo) dialogo.close() })
  document.body.append(dialogo)
  dialogo.showModal()
}

function detalhesPedido(id) {
  const p = pedidos.find((pedido) => pedido.id === id)
  if (!p) return
  abrirDialogo(p.id, `<div class="dialogo__conteudo"><h3>${p.nome}</h3>${badge(etapas[p.status].nome, etapas[p.status].tom)}
    <dl><div><dt>Quantidade</dt><dd>${p.itens}</dd></div><div><dt>Local</dt><dd>${p.local}</dd></div><div><dt>Atualização</dt><dd>${p.data}</dd></div><div><dt>Prioridade</dt><dd>${p.prioridade ? 'Alta' : 'Normal'}</dd></div></dl></div>`)
}

app.addEventListener('click', (evento) => {
  const botao = evento.target.closest('button')
  if (!botao) return
  const { pagina, filtro, acao, pedido } = botao.dataset
  if (pagina) {
    estado.pagina = pagina
    estado.filtro = filtro || 'todos'
    estado.busca = ''
    estado.menu = false
    renderizar('main h1')
    window.scrollTo({ top: 0 })
  } else if (acao === 'menu') {
    estado.menu = !estado.menu
    renderizar(estado.menu ? '#menu-operacao [aria-current]' : '[data-acao="menu"]')
  } else if (acao === 'alertas') {
    abrirDialogo('Alertas recentes', `<div class="dialogo__conteudo"><ul class="alertas alertas--dialogo">${alertas.map((item) => `<li><span class="alertas__icone tom-${item.tom}">${icone(item.icone)}</span><span><strong>${item.nome}</strong><small>${item.detalhe}</small></span><time>${item.quando}</time></li>`).join('')}</ul></div>`)
  } else if (pedido) {
    detalhesPedido(pedido)
  }
})

app.addEventListener('change', (evento) => {
  const { id, value } = evento.target
  if (id === 'periodo' && value in periodos) {
    estado.periodo = value
    renderizar('#periodo')
  } else if (id === 'filtro-pedidos') {
    estado.filtro = value
    estado.busca = app.querySelector('[name="busca"]').value
    renderizar('#filtro-pedidos')
  }
})

app.addEventListener('submit', (evento) => {
  if (evento.target.id !== 'filtros-pedidos') return
  evento.preventDefault()
  estado.busca = new FormData(evento.target).get('busca')
  renderizar('[name="busca"]')
})

app.addEventListener('keydown', (evento) => {
  if (evento.key === 'Escape' && estado.menu) {
    estado.menu = false
    renderizar('[data-acao="menu"]')
  }
})

renderizar()
