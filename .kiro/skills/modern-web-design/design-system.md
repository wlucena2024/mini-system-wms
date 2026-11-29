# Design System — Fundação de tokens

Todo valor visual vem de **tokens** (variáveis CSS). Nunca espalhe hex, px de
espaçamento ou tamanhos de fonte soltos pelo código. Centralize em `:root` e
consuma via `var(--token)`. Isso garante consistência e troca de tema numa linha.

## Cores

Trabalhe com papéis semânticos, não cores cruas. "primária", "superfície",
"texto-secundário" — não "azul", "cinza-claro".

### Escala de papéis

- **Primária** (ação principal, links, estado ativo) + hover/active + "soft" (fundo
  translúcido da primária para badges/realces).
- **Secundária / destaque** (acento premium, usado com parcimônia).
- **Neutros**: fundo da app, superfície (cards/painéis), superfície elevada,
  bordas, divisores.
- **Texto**: primário (títulos/corpo), secundário (apoio), terciário (placeholder/
  desabilitado), inverso (sobre fundo escuro).
- **Semânticos de estado**: sucesso, alerta, erro, info — cada um com uma versão
  "soft" (fundo) e uma "forte" (texto/ícone/borda).

### Exemplo de implementação (tema claro + sidebar escura) — paleta "Aurax"

Paleta oficial da marca Aurax, derivada da logo (gradiente roxo → laranja):
primária roxo `#5b1f86`, destaque laranja `#ef7c3d`.

```css
:root {
  /* Primária (roxo Aurax) */
  --color-primary: #5b1f86;
  --color-primary-hover: #4c1a70;
  --color-primary-active: #3d1559;
  --color-primary-soft: #f3ebf9;          /* fundo translúcido/realce */
  --color-primary-contrast: #ffffff;      /* texto sobre a primária */

  /* Destaque (laranja Aurax) — ação/realce, com propósito */
  --color-accent: #ef7c3d;
  --color-accent-hover: #e06a29;
  --color-accent-soft: #fdeee2;
  --color-accent-contrast: #ffffff;

  /* Gradiente da marca (branding/logo) */
  --gradient-brand: linear-gradient(135deg, #5b1f86 0%, #ef7c3d 100%);

  /* Neutros / superfícies */
  --color-bg: #F8FAFC;                    /* fundo da aplicação */
  --color-surface: #FFFFFF;               /* cards, painéis, inputs */
  --color-surface-raised: #FFFFFF;        /* popovers/menus (com sombra maior) */
  --color-surface-sunken: #F1F5F9;        /* áreas recuadas, headers de tabela */

  /* Texto */
  --color-text: #0F172A;                  /* títulos e corpo */
  --color-text-secondary: #475569;        /* apoio */
  --color-text-tertiary: #94A3B8;         /* placeholder, desabilitado */
  --color-text-inverse: #F8FAFC;          /* sobre fundos escuros */

  /* Bordas / divisores */
  --color-border: #E2E8F0;
  --color-border-strong: #CBD5E1;
  --color-ring: #8B5CF6;                  /* anel de foco (acessível, roxo) */

  /* Estados semânticos */
  --color-success: #16A34A; --color-success-soft: #DCFCE7;
  --color-warning: #D97706; --color-warning-soft: #FEF3C7;
  --color-danger:  #DC2626; --color-danger-soft:  #FEE2E2;
  --color-info:    #2563EB; --color-info-soft:    #DBEAFE;

  /* Sidebar escura (roxo profundo da marca) */
  --color-sidebar-bg: #2A0F42;
  --color-sidebar-surface: #3D1559;       /* item hover/ativo */
  --color-sidebar-text: #D8C7E6;
  --color-sidebar-text-active: #FFFFFF;
  --color-sidebar-border: #3D1559;
  --color-sidebar-accent: #EF7C3D;        /* realce do item ativo (laranja) */
}
```

Regras:
- Contraste de texto normal ≥ 4.5:1; texto grande/ícones ≥ 3:1 (ver `accessibility.md`).
- Cor **nunca** é o único portador de informação (status tem texto/ícone também).
- Máximo de UMA cor de destaque por tela além da primária. Resto é neutro.

## Tipografia

Uma família principal (system stack ou a fonte do projeto). Escala modular, pesos
limitados (400 / 500 / 600; use 700 só para números/destaque pontual).

```css
:root {
  --font-sans: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, "Inter",
               Helvetica, Arial, sans-serif;
  --font-mono: "JetBrains Mono", "Fira Code", ui-monospace, monospace;

  --text-xs: 0.75rem;    /* 12 — legendas, badges */
  --text-sm: 0.875rem;   /* 14 — corpo denso, tabelas, labels */
  --text-base: 1rem;     /* 16 — corpo padrão */
  --text-lg: 1.125rem;   /* 18 — subtítulo */
  --text-xl: 1.25rem;    /* 20 — título de seção */
  --text-2xl: 1.5rem;    /* 24 — título de página */
  --text-3xl: 1.875rem;  /* 30 — hero/raro em app */

  --leading-tight: 1.25;
  --leading-normal: 1.5;

  --weight-normal: 400;
  --weight-medium: 500;
  --weight-semibold: 600;
}
```

Hierarquia: título de página `--text-2xl`/semibold; seção `--text-xl`/semibold;
rótulo `--text-sm`/medium; corpo `--text-sm` ou `--text-base`/normal; auxiliar
`--text-xs`/`--color-text-secondary`. Em apps densos (WMS/ERP/dashboard), o corpo
de tabela costuma ser `--text-sm`.

## Espaçamento (escala base-4)

```css
:root {
  --space-1: 4px;  --space-2: 8px;  --space-3: 12px; --space-4: 16px;
  --space-5: 20px; --space-6: 24px; --space-8: 32px; --space-10: 40px;
  --space-12: 48px; --space-16: 64px;
}
```

Use a escala; não invente `13px`, `7px`. Padding interno de botão/input, gaps de
grid, margens de seção — tudo sai daqui. Densidade consistente > densidade "bonita"
numa tela só.

## Raio, borda, sombra, elevação

```css
:root {
  --radius-sm: 6px;    /* inputs, botões, badges */
  --radius-md: 8px;    /* cards, painéis */
  --radius-lg: 12px;   /* modais, superfícies grandes */
  --radius-full: 9999px; /* avatares, toggles — NÃO para botões comuns */

  --border-width: 1px;

  --shadow-xs: 0 1px 2px rgba(15, 23, 42, 0.04);
  --shadow-sm: 0 1px 3px rgba(15, 23, 42, 0.08), 0 1px 2px rgba(15,23,42,0.04);
  --shadow-md: 0 4px 12px rgba(15, 23, 42, 0.08);
  --shadow-lg: 0 12px 32px rgba(15, 23, 42, 0.12); /* modais, popovers */
}
```

Sombra é sutil e indica elevação real (dropdown, modal, toast). Não jogue sombra
pesada em todo card. Prefira **borda de 1px** para delimitar superfícies planas e
reserve sombra para o que realmente flutua.

## Z-index (camadas previsíveis)

```css
:root {
  --z-base: 0; --z-sticky: 100; --z-dropdown: 1000; --z-overlay: 1100;
  --z-modal: 1200; --z-toast: 1300; --z-tooltip: 1400;
}
```

## Motion

```css
:root {
  --ease-standard: cubic-bezier(0.2, 0, 0, 1);
  --duration-fast: 120ms;   /* hover, foco */
  --duration-base: 200ms;   /* abrir/fechar dropdown */
  --duration-slow: 280ms;   /* modal, drawer */
}
@media (prefers-reduced-motion: reduce) {
  *, *::before, *::after {
    animation-duration: 0.01ms !important;
    transition-duration: 0.01ms !important;
    scroll-behavior: auto !important;
  }
}
```

## Dark mode (opcional, mas estruture para)

Se o projeto exigir, redefina os mesmos tokens sob `[data-theme="dark"]` em vez de
duplicar regras. Os componentes consomem tokens e "simplesmente funcionam".
