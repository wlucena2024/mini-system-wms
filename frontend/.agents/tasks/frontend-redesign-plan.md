# Implementation Plan — Aurax WMS frontend redesign & evolução

Trabalho direto em `c:\mini-system-wms\frontend` (sem worktree). PowerShell: separador `;`, nunca `&&`.
Verificação em TODO item: a partir de `c:\mini-system-wms\frontend` rodar `npx tsc --noEmit` e `npm run build` (NÃO rodar `npm run dev`). Baseline confirmado verde antes do plano.
NÃO rodar git. NÃO tocar em `c:\mini-system-wms\backend`. NÃO adicionar dependências novas (react, react-dom, react-router-dom, @tanstack/react-query, lucide-react já cobrem tudo).

Fonte da verdade de cores/tipografia/espaçamento: tokens Aurax (indigo #4F46E5) de `.kiro/skills/modern-web-design/design-system.md`. Contrato REST: `c:\mini-system-wms\frontend-contract.md`.

Decisões de design registradas inline (sem design doc separado). Ordem por dependência: tokens → shell → componente Botão → aplicação por página → regras de status → split Produto/Estoque → novas telas Estoque/Movimentações.

---

## Bloco 1 — Fundação de tokens (index.css)

- [ ] 1. Reescrever `src/index.css` com os tokens Aurax do design-system.md e adaptar os estilos base/classes existentes aos novos nomes de token.
      Decisão: manter a estratégia atual de CSS global com classes utilitárias (`.btn`, `.table`, `.field`, `.badge`, `.state`, `.modal`, `.toast`) — o projeto não usa CSS Modules nem lib de UI; trocar de abordagem seria risco desnecessário. Introduzir TODOS os tokens Aurax: primária indigo (`--color-primary`/hover/active/soft/contrast), accent violet, neutros/superfícies (`--color-bg`, `--color-surface`, `--color-surface-raised`, `--color-surface-sunken`), texto (primary/secondary/tertiary/inverse), bordas (`--color-border`/strong/ring), semânticos com soft (success/warning/danger/info), e os tokens de sidebar escura (`--color-sidebar-bg`, `--color-sidebar-surface`, `--color-sidebar-text`, `--color-sidebar-text-active`, `--color-sidebar-border`). Tipografia (`--font-sans`/mono, escala `--text-xs..3xl`, leading, weights), espaçamento base-4 (`--space-1..16`), raios (`--radius-sm/md/lg/full`), sombras (`--shadow-xs/sm/md/lg`), z-index (`--z-*`), motion (`--ease-standard`, `--duration-*`) e o bloco `@media (prefers-reduced-motion: reduce)`.
      Compat: manter aliases dos tokens antigos ainda referenciados (`--color-text-muted` → `--color-text-secondary`, `--radius` → `--radius-md`, `--font-size-*`, `--tone-*-bg/fg`) OU atualizar todas as referências. Preferir atualizar classes para os novos tokens e remover aliases ao final. Badges de status passam a usar as versões soft/forte dos semânticos.
      Files: src/index.css
      Verify: `npx tsc --noEmit` (CSS não afeta tsc, mas garante nada quebrou) e `npm run build` — build passa; abrir visualmente não é possível aqui, revisar no checklist.

## Bloco 2 — App shell (Layout + Sidebar + topbar)

- [ ] 2. Refatorar `src/components/Layout.tsx` e `src/components/Sidebar.tsx` para o shell SaaS: sidebar escura fixa à esquerda (240–260px, `--color-sidebar-bg`) com marca "Aurax WMS" no topo + navegação com ícones lucide (item ativo com realce da primária e `aria-current="page"` — NavLink já expõe isActive). Topbar (~56–64px, borda inferior) com título da página e espaço para ações. Conteúdo com `padding: var(--space-6) var(--space-8)` e `max-width` ~1280–1440px centralizado.
      Responsivo: < 1024px a sidebar vira drawer off-canvas controlado por botão hambúrguer na topbar; overlay escurecido; fecha com Esc e clique no overlay; foco gerenciado; navegação acessível por teclado. Estado do drawer via `useState` no Layout, passado à Sidebar. Título da topbar derivado da rota (mapa rota→título) ou via contexto simples.
      Adicionar as classes CSS correspondentes em `src/index.css` (`.app-shell`, `.sidebar` escura, `.topbar`, `.content`, estados de drawer/hambúrguer e breakpoints).
      Files: src/components/Layout.tsx, src/components/Sidebar.tsx, src/index.css
      Verify: `npx tsc --noEmit` e `npm run build` — passam.

## Bloco 3 — Componente Botão + padronização de compartilhados

- [ ] 3. Criar `src/components/Button.tsx`: componente reutilizável com props `variant` ('primary'|'secondary'|'ghost'|'danger'), `size` ('sm'|'md'|'lg'), `loading` (spinner substitui ícone, texto permanece, fica disabled), `iconLeft`/`iconRight`, repassando props nativas de `<button>`. Render classes `btn btn--{variant} btn--{size}`. Garantir foco visível e estados hover/active/disabled via tokens.
      Decisão: um único componente Button; os `icon-btn` de tabela permanecem como estão (ação de ícone de linha), mas revisados para tokens. Não trocar tudo de uma vez — adotar Button nas ações primárias/secundárias/danger das páginas no Bloco 4.
      Revisar os demais compartilhados para consumir tokens e os padrões de components.md: `Modal.tsx` (trap de foco básico, overlay com `--color`, `--radius-lg`, `--shadow-lg`, animação com duration-slow respeitando reduced-motion), `StatusBadge.tsx` (mapear ENTRADA/SAIDA/RESERVA/LIBERACAO_RESERVA além dos status existentes), `Toast.tsx`, `ConfirmDialog.tsx`, `EmptyState.tsx`, `ErrorState.tsx`, `Spinner.tsx` + adicionar Skeleton opcional de linhas de tabela.
      Files: src/components/Button.tsx, src/components/Modal.tsx, src/components/StatusBadge.tsx, src/components/Toast.tsx, src/components/ConfirmDialog.tsx, src/index.css (classes de botão/skeleton)
      Verify: `npx tsc --noEmit` e `npm run build` — passam.

## Bloco 4 — Regras de botão por status + aplicação do visual por página

- [ ] 4. Corrigir as regras de ação por status e aplicar o novo visual/Button em todas as páginas existentes, preservando TODA a funcionalidade.
      Regras (esconder a ação, não só desabilitar; o backend ainda retorna 409 como defesa):
      - `RecebimentosPage.tsx`: botão "Cancelar" só quando `status === 'RASCUNHO'` (hoje aparece para CONFIRMADO — corrigir de `status !== 'CANCELADO'` para `status === 'RASCUNHO'`). "Confirmar" permanece só em RASCUNHO.
      - `ExpedicoesPage.tsx`: "Cancelar" só quando `status === 'PENDENTE'` (hoje aparece para EXPEDIDO — corrigir de `status !== 'CANCELADO'` para `status === 'PENDENTE'`). "Expedir" permanece só em PENDENTE.
      - `PedidosPage.tsx`: já correto (`status !== 'CANCELADO' && status !== 'EXPEDIDO'`) — manter; só migrar para Button/tokens.
      Aplicar Button e tokens em Dashboard, Unidades, Produtos, Recebimentos, Pedidos, Expedições, Estratégias. NÃO inventar dados no dashboard — manter endpoints reais já usados (produtos, baixo-estoque, relatório, alertas). Consistência total de header de página, filtros, tabelas, modais, estados loading/vazio/erro.
      Files: src/pages/*.tsx (todas), ajustes pontuais em src/index.css
      Verify: `npx tsc --noEmit` e `npm run build` — passam; revisar regras de status manualmente contra os enums do contrato.

## Bloco 5 — Separar Produto/Estoque + inativar-vs-excluir

- [ ] 5. `ProdutosPage.tsx`: cadastro foca em dados do produto (sem saldos em destaque). Na remoção, se `saldoFisico > 0` a ação oferece APENAS "Inativar" (DELETE lógico => ativo=false) via ConfirmDialog com texto adequado; se `saldoFisico === 0` permite "Excluir" (mesmo endpoint DELETE, texto diferente). Produtos inativos podem ser reativados (PUT com ativo via atualização / ou alternar filtro ativo e reativar). Adicionar filtro ativo/inativo na listagem e ação "Reativar" para inativos (usar `useAtualizarProduto` reenviando os campos — o contrato não expõe campo ativo em CadastroProdutoRequest; decisão: reativar via re-criação não é possível, então a reativação usa o mesmo DELETE-toggle se o backend suportar; se não houver endpoint de reativar, documentar como limitação e manter apenas inativar/excluir). Manter colunas de saldo mínimas aqui — o detalhamento de estoque migra para a nova tela.
      Files: src/pages/ProdutosPage.tsx, src/hooks/useProdutos.ts (se precisar de filtro ativo param)
      Verify: `npx tsc --noEmit` e `npm run build` — passam.

## Bloco 6 — Tipos/API/hook de Movimentações + rotas/sidebar

- [ ] 6. Criar a camada de dados das novas telas seguindo o padrão dos módulos existentes (api/ + hooks/ + types.ts).
      types.ts: adicionar `TipoMovimentacao = 'ENTRADA'|'SAIDA'|'RESERVA'|'LIBERACAO_RESERVA'` e `MovimentacaoResponse { id, transacaoId, produtoId, produtoCodigo, produtoNome, tipo: TipoMovimentacao, quantidade, dataHora, origemTipo, origemId, origemNumero, observacao }`.
      api/movimentacoes.ts: `listarMovimentacoes(filtro)` via `GET /api/movimentacoes` com query params opcionais tipo, produtoId, transacaoId, inicio, fim, origemTipo. Interface `ListarMovimentacoesFiltro`.
      hooks/useMovimentacoes.ts: `useMovimentacoes(filtro)` com react-query, keys `['movimentacoes', filtro]`.
      Files: src/api/types.ts, src/api/movimentacoes.ts, src/hooks/useMovimentacoes.ts
      Verify: `npx tsc --noEmit` e `npm run build` — passam.

## Bloco 7 — Tela Estoque + tela Movimentações + rotas/sidebar

- [ ] 7. Criar `src/pages/EstoquePage.tsx` e `src/pages/MovimentacoesPage.tsx`, registrar rotas em `App.tsx` e itens na `Sidebar.tsx`.
      EstoquePage: lista produtos (GET /api/produtos via useProdutos) com saldoFisico, saldoReservado, saldoDisponivel, estoqueMinimo; realce de linha quando `saldoDisponivel <= estoqueMinimo` (estoque baixo, badge + texto). Cada linha com atalho para o histórico de movimentações daquele produto → navega para `/movimentacoes?produtoId={id}`. Estados loading/vazio/erro.
      MovimentacoesPage: consome useMovimentacoes com barra de filtros (tipo, produtoId, transacaoId, inicio, fim, origemTipo) lendo query params iniciais (useSearchParams). Tabela com badge por tipo (ENTRADA verde / SAIDA vermelho / RESERVA e LIBERACAO_RESERVA neutros), dataHora formatada, produto, quantidade, origem (origemTipo/origemNumero), transacaoId truncado com tooltip (title). Ordenação desc por dataHora (backend já ordena; não reordenar). Estados loading/vazio/erro — se o endpoint ainda não existir, ErrorState trata a falha de rede graciosamente (SEM dados mockados).
      App.tsx: rotas `estoque` e `movimentacoes`. Sidebar: itens "Estoque" (ícone Boxes ou Warehouse) e "Movimentações" (ícone ArrowLeftRight ou ScrollText).
      Files: src/pages/EstoquePage.tsx, src/pages/MovimentacoesPage.tsx, src/App.tsx, src/components/Sidebar.tsx
      Verify: `npx tsc --noEmit` e `npm run build` — passam.

## Observações / gaps assumidos

- Reativação de produto inativo: o contrato não define endpoint explícito de "reativar" nem campo `ativo` em `CadastroProdutoRequest`. Assumir que a listagem pode filtrar `ativo=false` e, se o backend não oferecer reativação, manter apenas inativar/excluir e sinalizar a limitação. Não inventar endpoint.
- `/api/movimentacoes`: criado em paralelo por outro agente; implementar cliente conforme contrato descrito no prompt; tela tolera ausência via ErrorState.
- Topbar title: derivar de um mapa rota→título no Layout (simples, sem lib nova).
