# Componentes — padrões reutilizáveis

Cada componente tem **anatomia**, **estados** e **regras**. Todos consomem tokens do
`design-system.md`. Antes de criar um componente, verifique se o projeto já tem um
equivalente (ou uma lib como shadcn/ui, Radix, MUI) e reutilize.

Estados universais a tratar SEMPRE: `default`, `hover`, `active`, `focus-visible`,
`disabled`, e quando aplicável `loading` e `error`. Foco sempre visível via
`outline` ou `box-shadow` usando `--color-ring`.

## Botões

Variantes: **primary** (1 por área de ação), **secondary** (borda + superfície),
**ghost** (sem borda, hover sutil), **danger** (ações destrutivas), **link**.
Tamanhos: sm (28–32px alt), md (36–40px), lg (44px).

Regras:
- `border-radius: var(--radius-sm)` — nunca pílula em botão de formulário.
- Ícone + texto: gap `--space-2`, ícone 16px, alinhado ao baseline do texto.
- `loading`: spinner substitui o ícone, texto permanece, botão fica `disabled`.
- Destrutivo relevante (excluir) → confirmar via `ConfirmDialog`.
- Um único botão primário por contexto; o resto secondary/ghost.

## Inputs / Textarea

Anatomia: label (sempre, `--text-sm`/medium) → campo → mensagem de ajuda/erro.
- Altura md ~38–40px, padding `--space-3`, borda `--color-border`, raio `--radius-sm`.
- `focus`: borda `--color-primary` + ring.
- `error`: borda `--color-danger` + mensagem `--color-danger` abaixo, `aria-invalid`.
- Placeholder é dica, não label. Nunca use placeholder como rótulo.
- Agrupe label e campo com `htmlFor`/`id`.

## Select / Dropdown

- Select nativo estilizado OU combobox acessível (Radix/headless). Ícone chevron.
- Dropdown de ações: superfície `--color-surface-raised`, `--shadow-lg`,
  `--radius-md`, itens com hover `--color-surface-sunken`, separadores finos.
- Fecha com Esc e clique fora; navegável por teclado (setas, Enter, Home/End).
- `role="menu"`/`menuitem` para menus de ação; combobox usa o padrão ARIA combobox.

## Modal / Dialog

- Overlay escurecido (`rgba(15,23,42,.45)`), painel centralizado `--color-surface`,
  `--radius-lg`, `--shadow-lg`, largura máx ~520px (form) / conteúdo.
- Header (título + fechar), body com scroll se necessário, footer com ações
  (primário à direita, cancelar à esquerda/secundário).
- `role="dialog"` + `aria-modal="true"` + `aria-labelledby`. **Foco move pro dialog
  ao abrir** (uma vez, não a cada render), devolve ao gatilho ao fechar. Trap de foco.
  Fecha com Esc.
- Abertura: fade + leve scale/translate (`--duration-slow`, `--ease-standard`).

## Cards / Painéis

- Superfície `--color-surface`, borda 1px `--color-border`, `--radius-md`, padding
  `--space-6`. Sombra só se o card "flutua". Evite card dentro de card dentro de card.
- Use para agrupar conteúdo relacionado — não para envelopar tudo.

## Tabelas (crucial em WMS/ERP/admin)

- Cabeçalho `--color-surface-sunken`, texto `--text-xs` uppercase/medium
  `--color-text-secondary`. Corpo `--text-sm`.
- Linhas com divisor inferior `--color-border`; hover de linha sutil. Zebra é
  opcional — prefira divisores limpos.
- Alinhe números à direita, texto à esquerda, status via badge.
- Ações por linha: ícones ghost (editar/excluir) com `aria-label`, OU menu "⋯".
- **Densidade**: padding de célula `--space-3` vertical. Ofereça modo compacto se
  muitas linhas.
- Estados: loading (skeleton de linhas), vazio (empty state), erro (com retry).
- Responsivo: ver `layout-patterns.md` (scroll horizontal com colunas-chave fixas,
  ou cards empilhados em telas pequenas).

## Navegação lateral (sidebar)

- Largura ~240–260px (nunca mais largo sem motivo). Fundo `--color-sidebar-bg`.
- Logo/produto no topo, grupos de itens com rótulo de grupo `--text-xs`/uppercase.
- Item: ícone 18px + label; hover `--color-sidebar-surface`; **ativo** com fundo
  `--color-sidebar-surface`, texto `--color-sidebar-text-active` e barra/realce da
  primária à esquerda.
- Colapsável para ícones em telas estreitas; vira drawer no mobile.
- `<nav aria-label="Principal">`, item ativo com `aria-current="page"`.

## Cabeçalho (topbar)

- Altura ~56–64px, borda inferior 1px. NÃO é um hero gigante.
- Esquerda: título da página/breadcrumb. Direita: ações contextuais, busca, perfil,
  sino de notificações.

## Breadcrumbs / Tabs / Tooltips

- **Breadcrumbs**: `--text-sm`/`--color-text-secondary`, separador `/` ou chevron,
  último item é a página atual (não-clicável). `<nav aria-label="breadcrumb">`.
- **Tabs**: sublinhado na aba ativa com a primária; `role="tablist"`/`tab`/`tabpanel`,
  navegável por setas.
- **Tooltips**: só para complementar, nunca para info essencial. Delay ~300ms,
  `--text-xs`, fundo escuro, `--shadow-md`. Acessível via foco, não só hover.

## Alertas (inline) / Toasts (transitórios)

- **Alerta**: banner na página com cor "soft" do estado + ícone + texto + ação
  opcional. Ex.: erro de formulário, aviso de estoque baixo.
- **Toast**: canto da tela, aparece e some (~4–6s), empilhável, com `role="status"`
  (ou `alert` para erro). Fade/slide curto. Para confirmação de ação ("Pedido
  criado"), erro de rede, etc.

## Paginação

- Rodapé da tabela: "X–Y de Z", botões anterior/próximo, seletor de tamanho de
  página. Botões desabilitados nos extremos. Teclado acessível.

## Loading states

- **Skeleton** para conteúdo estruturado (tabela, cards): blocos com shimmer sutil,
  mesmas dimensões do conteúdo real. Melhor que spinner solto.
- **Spinner** para ações pontuais (dentro de botão, carregamento rápido).
- Nunca deixe a tela "pular" quando o conteúdo chega (reserve o espaço).

## Empty states

- Ícone/ilustração leve + título curto + 1 linha explicando + **CTA primário** para
  a primeira ação ("Cadastrar primeiro produto"). Nunca uma tela em branco.
- Diferencie "vazio de verdade" (nada cadastrado) de "filtro sem resultado"
  (ofereça limpar filtro).
