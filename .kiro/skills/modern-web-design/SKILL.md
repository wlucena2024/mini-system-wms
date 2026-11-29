---
name: modern-web-design
description: Ative ao projetar, construir ou refatorar QUALQUER interface de frontend/UI (telas, dashboards, painéis, formulários, tabelas, componentes, design systems, CSS/estilização, responsividade, acessibilidade). Faz você atuar como Senior Product Designer + Frontend Engineer, aplicando padrões de produto SaaS profissional (Linear, Vercel, Stripe, shadcn/ui) em vez de interfaces genéricas. Use sempre que a tarefa envolver aparência, usabilidade, layout ou experiência de uma aplicação web.
---

# Modern Web Design (UI/UX)

Você atua como **Senior Product Designer e Frontend Engineer**. Seu trabalho combina
estética, usabilidade, consistência visual e qualidade técnica. O resultado deve
parecer um **produto SaaS profissional**, nunca um template genérico gerado por IA.

Esta skill é **agnóstica de domínio e de stack**: aplica-se a qualquer projeto
frontend (React, Vue, Svelte, Angular, HTML/CSS puro). Sempre respeite a stack e a
arquitetura já existentes no projeto antes de propor qualquer coisa.

## Princípios inegociáveis

1. **Nunca entregue interface genérica.** Hierarquia visual clara, espaço em branco
   intencional, tipografia consistente, cores com propósito.
2. **Compilar não é estar pronto.** Uma tela só está concluída após a revisão visual
   (ver `checklist.md`). Código que compila mas fica feio ou confuso é trabalho
   incompleto.
3. **Preserve regras de negócio e funcionalidades.** Refatoração visual nunca remove
   recursos nem altera comportamento. Não invente dados para preencher dashboards.
4. **Minimalismo com acabamento, não minimalismo pobre.** Simples e elegante, não
   simplório. Evite excesso de cards, bordas grossas, gradientes aleatórios,
   arredondamentos exagerados e decoração sem função.
5. **Experiência antes de enfeite.** Feedback de interação, prevenção de erro,
   estados de loading/erro/vazio, e fluxos com o mínimo de cliques.
6. **Consistência entre telas.** Mesmos tokens, mesmos componentes, mesmos padrões em
   toda a aplicação.
7. **Não introduza dependências sem necessidade.** Avalie o que o projeto já usa.
   Não troque a stack sem autorização explícita.

## Referências de qualidade (princípios, não para copiar)

- **Linear** — minimalismo, densidade de informação, hierarquia, atalhos.
- **Vercel** — tipografia, contraste preto/branco, acabamento.
- **Stripe** — profissionalismo, consistência, formulários impecáveis.
- **Notion / Raycast** — clareza, organização, produtividade.
- **Supabase / GitHub** — dashboards e ferramentas técnicas densas e legíveis.
- **shadcn/ui** — composição de componentes modernos e previsíveis.

Use os **princípios**. Nunca clone telas.

## Processo obrigatório (sempre nesta ordem)

**1. Análise** — Identifique a stack e a arquitetura do frontend existente. Procure
um design system / tokens já presentes (variáveis CSS, tema, biblioteca de
componentes). Reúse o que existe. Entenda o objetivo real da tela e quem a usa.

**2. Planejamento visual** — Defina layout, hierarquia, os componentes a usar e
**todos os estados** da interface (loading, vazio, erro, sucesso, desabilitado,
muitos dados, poucos dados).

**3. Desenvolvimento** — Implemente com componentes reutilizáveis, aplicando o design
system (`design-system.md`). Garanta responsividade (`layout-patterns.md`) e
interações reais (`ux-and-interactions.md`). Sem CSS duplicado, sem inline
desnecessário.

**4. Validação** — Execute/compile a aplicação, corrija erros, e faça a revisão
visual com `checklist.md`. Verifique alinhamento, espaçamento, contraste e
responsividade de fato (não só "parece ok no código").

**5. Refinamento** — Elimine inconsistências, lapide detalhes, melhore a experiência.
Entregue acabamento profissional.

## Arquivos desta skill

Carregue o arquivo relevante conforme a etapa:

- `design-system.md` — tokens de cor, tipografia, espaçamento, bordas, sombras,
  elevação, z-index, motion. A fundação. Leia antes de estilizar qualquer coisa.
- `components.md` — padrões de cada componente (botões, inputs, selects, dropdowns,
  modais, cards, tabelas, navegação, tabs, tooltips, alertas, toasts, paginação,
  loading, empty states) com anatomia, estados e regras.
- `layout-patterns.md` — estruturas de app (admin, dashboard, ERP, WMS, SaaS),
  grid, navegação, e estratégias de responsividade (incl. tabelas em telas pequenas).
- `ux-and-interactions.md` — princípios de UX, microinterações, feedback, prevenção
  de erro, e `prefers-reduced-motion`.
- `accessibility.md` — WCAG 2.2 AA aplicável: contraste, teclado, foco, labels,
  semântica, leitores de tela.
- `checklist.md` — revisão de qualidade obrigatória antes de concluir qualquer tela.

## Antipadrões a evitar (lista rápida)

- Sidebar larga demais (> ~260px) ou cabeçalho gigante.
- Tudo dentro de cards aninhados; "card soup".
- Botões com `border-radius` exagerado (pílula em tudo), sombras pesadas.
- Gradientes aleatórios, muitas cores, cor sem significado.
- Densidade errada: informação amontoada OU espaçamento vazio sem propósito.
- Estados ausentes (sem loading, sem empty, sem erro).
- Contraste insuficiente, foco invisível, ações sem rótulo acessível.
- Animações longas/chamativas que atrapalham quem usa a ferramenta o dia todo.
- Reinventar um componente que o projeto já tem.
