# Layout, composição e responsividade

## Estrutura base de uma aplicação (app shell)

Padrão para admin / dashboard / ERP / WMS / SaaS:

```
┌───────────┬──────────────────────────────────────┐
│           │  Topbar (título/breadcrumb · ações)   │
│  Sidebar  ├──────────────────────────────────────┤
│  (240px)  │                                        │
│           │   Área de conteúdo (max-width,         │
│  nav      │   padding generoso, scroll próprio)    │
│           │                                        │
└───────────┴──────────────────────────────────────┘
```

- Sidebar fixa à esquerda (240–260px), topbar fixa no topo da área de conteúdo.
- Conteúdo com `padding: var(--space-6) var(--space-8)` e, para telas largas, um
  `max-width` (~1280–1440px) centralizado para não esticar linhas de texto/tabela
  até a borda em monitores grandes.
- Uma superfície de fundo (`--color-bg`) atrás de cards/painéis `--color-surface`.

## Padrões por tipo de tela

- **Dashboard / painel**: linha de KPIs no topo (3–4 métricas, não 10), depois
  gráficos/listas em grid de 2–3 colunas. Dados reais; nunca invente números.
- **Listagem (CRUD)**: header da página (título + ação primária "Novo") → barra de
  filtros/busca → tabela → paginação. Ações de linha discretas.
- **Formulário**: 1 coluna para forms curtos; 2 colunas só para campos realmente
  relacionados. Agrupe em seções com título. Ações fixas no rodapé (sticky) em forms
  longos. Validação inline.
- **Detalhe**: header com título + status + ações; corpo em abas ou seções;
  informações secundárias numa coluna lateral.
- **Monitoramento (WMS/estoque)**: densidade alta, tabelas grandes, badges de status,
  realce de linhas críticas (ex.: estoque baixo), atualização clara.

## Grid e espaçamento

- Use CSS grid/flex com `gap` da escala (`--space-4`/`--space-6`). Não use margens
  manuais inconsistentes.
- Alinhe tudo a uma grade implícita; evite elementos "soltos" desalinhados.

## Responsividade (adaptar, não encolher)

Breakpoints sugeridos:

```css
/* mobile-first */
--bp-sm: 640px;   /* celular grande */
--bp-md: 768px;   /* tablet */
--bp-lg: 1024px;  /* notebook */
--bp-xl: 1280px;  /* desktop */
```

- **Desktop/notebook**: shell completo (sidebar + topbar + conteúdo).
- **Tablet (< lg)**: sidebar colapsa para ícones ou vira drawer sob um botão
  "hambúrguer"; conteúdo ocupa a largura.
- **Mobile (< md)**: sidebar vira drawer off-canvas; KPIs empilham 1 coluna; grids
  de 2–3 colunas viram 1; ações menos usadas vão para menu "⋯".

### Tabelas em telas pequenas (decisão por caso)

1. **Scroll horizontal** com a 1ª coluna (identificador) fixa (`position: sticky`).
   Bom quando todas as colunas importam.
2. **Cartões empilhados**: cada linha vira um card com `label: valor`. Bom para
   poucas colunas e leitura no celular.
3. **Colunas priorizadas**: esconde colunas secundárias no mobile, mantém as
   essenciais; detalhe completo ao tocar na linha.

Escolha a estratégia conforme a densidade da tabela — não deixe uma tabela larga
simplesmente "vazar" quebrando o layout.

## Teste real de responsividade

Na validação, verifique de fato em ~375px (mobile), ~768px (tablet) e ≥1280px
(desktop): nada corta, nada sobrepõe, navegação acessível, toque confortável
(alvos ≥ 40px no mobile). Não confie em "parece ok no código".
