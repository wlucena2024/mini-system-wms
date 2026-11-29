# Implementation Plan — Frontend WMS (Fase 2)

SPA React 18 + TypeScript (strict) + Vite + lucide-react + react-router-dom, consumindo o backend Quarkus em `http://localhost:8080` via REST sob `/api`. Fonte da verdade: `c:\mini-system-wms\frontend-contract.md` (DTOs confirmados contra o código-fonte Java em `backend/src/main/java`).

## Regras de ambiente (CRÍTICO)
- Trabalhar DIRETAMENTE em `c:\mini-system-wms\frontend`. Nunca tocar em `backend/`.
- Shell PowerShell no Windows: separador `;`, NUNCA `&&`.
- NÃO rodar NENHUM comando git. Não criar `.git`. Não versionar nada.
- NÃO rodar servidor de dev (`npm run dev`) em foreground. Verificação = `npm run build` e `npx tsc --noEmit`.
- Node disponível no PATH (confirmado Node v24, npm v11).

## Decisões de arquitetura (com justificativa)
- **Vite + React + TS** scaffold via `npm create vite@latest . -- --template react-ts` dentro da pasta frontend já criada (gera em diretório não-vazio; mover/limpar conflitos de `.agents` não é necessário pois o template não escreve lá). Razão: Vite é o padrão atual para SPA React, build rápido e `tsc --noEmit` nativo.
- **Cliente HTTP via `fetch` encapsulado** em `src/api/` (sem axios). Razão: requisito pede fetch tipado; menos dependências. `client.ts` centraliza base URL (`import.meta.env.VITE_API_BASE_URL` default `http://localhost:8080`), serialização JSON, e parsing de `ErrorResponse` (incluindo 422 com `violations`). O caso CSV usa `Content-Type: text/csv` com corpo cru.
- **Estado de servidor via `@tanstack/react-query`**. Razão: os 7 módulos repetem o padrão listar/mutar/invalidar; react-query elimina boilerplate de loading/erro/refetch e dá cache consistente entre telas (ex.: dashboard e produtos compartilham dados). É a opção marcada como permitida no prompt e reduz risco de estado manual divergente.
- **Roteamento via `react-router-dom`** com layout persistente (sidebar lucide + `<Outlet/>`).
- **Erros**: um tipo `ApiError` carregando `status`, `message` e `violations[]`; componentes de formulário mapeiam `violations` por `field`. 422 de regra de negócio (sem violations) vira toast.
- **Estados loading/erro/vazio**: componentes compartilhados `Spinner`, `ErrorState` (com retry via `refetch`), `EmptyState`. Toda tela de lista usa os três.
- **Idioma**: toda a UI em português. **Acessibilidade**: `<label htmlFor>`, foco visível, `aria-*` em diálogos/alertas, contraste adequado.

## Estrutura de pastas
```
frontend/
  .env                      # VITE_API_BASE_URL=http://localhost:8080
  index.html
  package.json
  tsconfig.json / tsconfig.node.json
  vite.config.ts
  src/
    main.tsx                # QueryClientProvider + RouterProvider
    App.tsx                 # rotas
    index.css               # estilos globais minimalistas (design tokens)
    api/
      client.ts             # fetch wrapper + ApiError + baseUrl
      types.ts              # espelho dos DTOs + enums do contrato
      unidades.ts  produtos.ts  recebimentos.ts  pedidos.ts
      expedicoes.ts  estrategias.ts  alertas.ts
    components/
      Layout.tsx  Sidebar.tsx
      Spinner.tsx  ErrorState.tsx  EmptyState.tsx
      Modal.tsx   ConfirmDialog.tsx  Toast.tsx (+ provider/hook)
      StatusBadge.tsx  FieldError.tsx
    hooks/                  # um hook react-query por recurso (useUnidades, etc.)
    pages/
      DashboardPage.tsx
      UnidadesPage.tsx  ProdutosPage.tsx
      RecebimentosPage.tsx  PedidosPage.tsx  ExpedicoesPage.tsx
      EstrategiasPage.tsx
```

## Mapa tela → endpoints (do contrato)
- Dashboard: `GET /api/produtos`, `GET /api/alertas/produtos-baixo-estoque`, `GET /api/alertas`, `POST /api/alertas/{id}/marcar-lido`, `GET /api/pedidos/relatorio`.
- Unidades: `GET/POST/PUT/DELETE /api/unidades`.
- Produtos: `GET/POST/PUT/DELETE /api/produtos` (+ `GET /api/unidades` p/ dropdown).
- Recebimentos: `GET/POST /api/recebimentos`, `POST /api/recebimentos/{id}/confirmar|cancelar`.
- Pedidos: `POST/GET /api/pedidos`, `POST /api/pedidos/{id}/cancelar`, `POST /api/pedidos/importar-csv`, `GET /api/pedidos/relatorio`.
- Expedições: `GET/POST /api/expedicoes`, `POST /api/expedicoes/{id}/expedir|cancelar`.
- Estratégias: `GET/PUT /api/estrategias/{estoque|pedido|recebimento|expedicao}`.

---

# Passos ordenados

- [ ] 1. Scaffold do projeto Vite + dependências + config base.
      Criar o projeto React-TS na pasta frontend, instalar `react-router-dom`, `@tanstack/react-query`, `lucide-react`; criar `.env` com `VITE_API_BASE_URL`; ajustar `tsconfig` (strict).
      Files: `frontend/package.json`, `frontend/vite.config.ts`, `frontend/tsconfig.json`, `frontend/.env`, `frontend/index.html`, `frontend/src/main.tsx`
      Verify: `npm install` conclui; `npm run build` passa; `npx tsc --noEmit` sem erros.

- [ ] 2. Camada de API tipada: `types.ts` (enums + todos os DTOs do contrato), `client.ts` (fetch wrapper, baseUrl, ApiError com violations, suporte text/csv) e um arquivo por recurso.
      Files: `frontend/src/api/types.ts`, `frontend/src/api/client.ts`, `frontend/src/api/{unidades,produtos,recebimentos,pedidos,expedicoes,estrategias,alertas}.ts`
      Verify: `npx tsc --noEmit` sem erros; `npm run build` passa.

- [ ] 3. App shell: layout com sidebar (ícones lucide), rotas para as 7 telas (páginas placeholder), providers (QueryClient + Router), componentes compartilhados de estado (Spinner/ErrorState/EmptyState), Modal/ConfirmDialog, Toast, StatusBadge, FieldError, e `index.css` com tokens minimalistas e acessíveis.
      Files: `frontend/src/App.tsx`, `frontend/src/components/*`, `frontend/src/index.css`, `frontend/src/pages/*` (placeholders)
      Verify: `npm run build` passa; `npx tsc --noEmit` sem erros.

- [ ] 4. Unidades de medida — CRUD completo (listar, criar, editar, excluir lógico) com modal de formulário, validação de `sigla` (<=10), estados loading/erro/vazio e tratamento de 422.
      Files: `frontend/src/pages/UnidadesPage.tsx`, `frontend/src/hooks/useUnidades.ts`
      Verify: `npm run build` passa; `npx tsc --noEmit` sem erros.

- [ ] 5. Produtos — CRUD; listagem com `saldoDisponivel/saldoFisico/saldoReservado` e badge quando `saldoDisponivel <= estoqueMinimo`; unidade via dropdown (`/api/unidades`); `estoqueMinimo` opcional.
      Files: `frontend/src/pages/ProdutosPage.tsx`, `frontend/src/hooks/useProdutos.ts`
      Verify: `npm run build` passa; `npx tsc --noEmit` sem erros.

- [ ] 6. Recebimentos — listar, criar (múltiplos itens: produto + quantidade), confirmar/cancelar, exibir status.
      Files: `frontend/src/pages/RecebimentosPage.tsx`, `frontend/src/hooks/useRecebimentos.ts`
      Verify: `npm run build` passa; `npx tsc --noEmit` sem erros.

- [ ] 7. Pedidos — criar (tipo FISICO/VIRTUAL, cliente, plataforma/numeroExterno p/ virtual, múltiplos itens), listar com filtros (tipo + período), cancelar, importar CSV (corpo text/csv + query params, exibindo `ImportarCsvResult`), e painel de relatório físico vs virtual por período. Exibir numero, status, modoBaixa.
      Files: `frontend/src/pages/PedidosPage.tsx`, `frontend/src/hooks/usePedidos.ts`
      Verify: `npm run build` passa; `npx tsc --noEmit` sem erros.

- [ ] 8. Expedições — listar, criar (escolher pedido), expedir, cancelar; exibir status e pedido vinculado (`pedidoNumero`).
      Files: `frontend/src/pages/ExpedicoesPage.tsx`, `frontend/src/hooks/useExpedicoes.ts`
      Verify: `npm run build` passa; `npx tsc --noEmit` sem erros.

- [ ] 9. Dashboard — cards de indicadores (nº produtos, produtos baixo estoque, pedidos físico vs virtual via relatório) + lista de alertas não lidos com botão marcar como lido; destaque para estoque baixo.
      Files: `frontend/src/pages/DashboardPage.tsx`, `frontend/src/hooks/useAlertas.ts`, `frontend/src/hooks/useDashboard.ts`
      Verify: `npm run build` passa; `npx tsc --noEmit` sem erros.

- [ ] 10. Painel de Estratégias — formulários para as 4 áreas (estoque, pedido, recebimento, expedicao) via GET/PUT, com os campos exatos de cada DTO.
      Files: `frontend/src/pages/EstrategiasPage.tsx`, `frontend/src/hooks/useEstrategias.ts`
      Verify: `npm run build` passa; `npx tsc --noEmit` sem erros.

- [ ] 11. Verificação de integração final: `npm run build` e `npx tsc --noEmit` limpos; conferir que as 7 rotas renderizam e que o cliente de API cobre todos os endpoints do contrato.
      Files: (nenhum novo)
      Verify: `npm run build` passa; `npx tsc --noEmit` sem erros.

## Lacunas / suposições
- `ErrorResponse` real inclui `error` e `path` além de `{status,message,timestamp,violations}` do contrato — os tipos tratam esses como opcionais; a UI usa apenas `status`, `message`, `violations`.
- `produtos` aceita filtro `?ativo=`; a UI lista ativos por padrão.
- Sem autenticação no contrato — nenhuma tela de login.
