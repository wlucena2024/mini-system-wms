# Exemplos de padrões de interface

Exemplos de referência (framework-agnósticos) mostrando a aplicação dos tokens. Use
como guia; adapte à stack e ao design system do projeto. Os nomes de classe são
ilustrativos.

## App shell (sidebar + topbar + conteúdo)

```html
<div class="app">
  <aside class="sidebar" aria-label="Navegação principal">
    <div class="sidebar__brand">Aurax WMS</div>
    <nav class="sidebar__nav">
      <span class="sidebar__group">Operação</span>
      <a class="sidebar__item is-active" aria-current="page" href="#">
        <svg class="icon" aria-hidden="true">…</svg> Dashboard
      </a>
      <a class="sidebar__item" href="#"><svg class="icon" aria-hidden="true">…</svg> Produtos</a>
      <a class="sidebar__item" href="#"><svg class="icon" aria-hidden="true">…</svg> Estoque</a>
      <!-- … -->
    </nav>
  </aside>
  <div class="app__main">
    <header class="topbar">
      <h1 class="topbar__title">Produtos</h1>
      <div class="topbar__actions">
        <button class="btn btn--primary">Novo produto</button>
      </div>
    </header>
    <main class="content"><!-- conteúdo da página --></main>
  </div>
</div>
```

```css
.app { display: grid; grid-template-columns: 240px 1fr; min-height: 100vh; }
.sidebar {
  background: var(--color-sidebar-bg); color: var(--color-sidebar-text);
  padding: var(--space-4); display: flex; flex-direction: column; gap: var(--space-2);
}
.sidebar__brand {
  color: var(--color-sidebar-text-active); font-weight: var(--weight-semibold);
  font-size: var(--text-lg); padding: var(--space-2) var(--space-3) var(--space-4);
}
.sidebar__group {
  font-size: var(--text-xs); text-transform: uppercase; letter-spacing: .04em;
  color: var(--color-text-tertiary); padding: var(--space-3) var(--space-3) var(--space-1);
}
.sidebar__item {
  display: flex; align-items: center; gap: var(--space-2);
  padding: var(--space-2) var(--space-3); border-radius: var(--radius-sm);
  color: var(--color-sidebar-text); text-decoration: none;
  font-size: var(--text-sm); transition: background var(--duration-fast) var(--ease-standard);
}
.sidebar__item:hover { background: var(--color-sidebar-surface); }
.sidebar__item.is-active {
  background: var(--color-sidebar-surface); color: var(--color-sidebar-text-active);
  box-shadow: inset 3px 0 0 var(--color-primary);
}
.topbar {
  height: 60px; display: flex; align-items: center; justify-content: space-between;
  padding: 0 var(--space-8); border-bottom: 1px solid var(--color-border);
  background: var(--color-surface);
}
.topbar__title { font-size: var(--text-2xl); font-weight: var(--weight-semibold); }
.content { padding: var(--space-6) var(--space-8); }

@media (max-width: 1024px) {
  .app { grid-template-columns: 1fr; }
  .sidebar { position: fixed; inset: 0 auto 0 0; width: 260px; transform: translateX(-100%);
             transition: transform var(--duration-slow) var(--ease-standard); z-index: var(--z-overlay); }
  .sidebar.is-open { transform: none; }
}
```

## Botão

```css
.btn {
  display: inline-flex; align-items: center; gap: var(--space-2);
  height: 38px; padding: 0 var(--space-4); border-radius: var(--radius-sm);
  font-size: var(--text-sm); font-weight: var(--weight-medium); cursor: pointer;
  border: 1px solid transparent; transition: background var(--duration-fast) var(--ease-standard);
}
.btn:focus-visible { outline: 2px solid var(--color-ring); outline-offset: 2px; }
.btn[disabled] { opacity: .5; cursor: not-allowed; }
.btn--primary { background: var(--color-primary); color: var(--color-primary-contrast); }
.btn--primary:hover { background: var(--color-primary-hover); }
.btn--secondary { background: var(--color-surface); color: var(--color-text); border-color: var(--color-border-strong); }
.btn--secondary:hover { background: var(--color-surface-sunken); }
.btn--ghost { background: transparent; color: var(--color-text-secondary); }
.btn--ghost:hover { background: var(--color-surface-sunken); }
.btn--danger { background: var(--color-danger); color: #fff; }
```

## Badge de status (cor + texto, nunca só cor)

```css
.badge {
  display: inline-flex; align-items: center; gap: var(--space-1);
  padding: 2px var(--space-2); border-radius: var(--radius-full);
  font-size: var(--text-xs); font-weight: var(--weight-medium);
}
.badge--success { background: var(--color-success-soft); color: var(--color-success); }
.badge--warning { background: var(--color-warning-soft); color: var(--color-warning); }
.badge--danger  { background: var(--color-danger-soft);  color: var(--color-danger); }
.badge--info    { background: var(--color-info-soft);    color: var(--color-info); }
.badge--neutral { background: var(--color-surface-sunken); color: var(--color-text-secondary); }
```

## Tabela

```css
.table { width: 100%; border-collapse: collapse; font-size: var(--text-sm); }
.table thead th {
  text-align: left; font-size: var(--text-xs); text-transform: uppercase;
  letter-spacing: .04em; color: var(--color-text-secondary); font-weight: var(--weight-medium);
  background: var(--color-surface-sunken); padding: var(--space-3); border-bottom: 1px solid var(--color-border);
}
.table tbody td { padding: var(--space-3); border-bottom: 1px solid var(--color-border); }
.table tbody tr:hover { background: var(--color-surface-sunken); }
.table .num { text-align: right; font-variant-numeric: tabular-nums; }
```

## Empty state

```html
<div class="empty">
  <svg class="empty__icon" aria-hidden="true">…</svg>
  <h3 class="empty__title">Nenhum produto cadastrado</h3>
  <p class="empty__desc">Cadastre o primeiro produto para começar a controlar o estoque.</p>
  <button class="btn btn--primary">Novo produto</button>
</div>
```

```css
.empty { display: grid; place-items: center; gap: var(--space-3);
  padding: var(--space-16) var(--space-6); text-align: center; color: var(--color-text-secondary); }
.empty__title { font-size: var(--text-lg); font-weight: var(--weight-semibold); color: var(--color-text); }
```

## Skeleton de carregamento

```css
.skeleton {
  background: linear-gradient(90deg, var(--color-surface-sunken) 25%,
    #eef2f7 37%, var(--color-surface-sunken) 63%);
  background-size: 400% 100%; border-radius: var(--radius-sm);
  animation: shimmer 1.4s ease infinite;
}
@keyframes shimmer { 0% { background-position: 100% 0; } 100% { background-position: -100% 0; } }
@media (prefers-reduced-motion: reduce) { .skeleton { animation: none; } }
```

## Modal (estrutura + foco)

- `role="dialog" aria-modal="true" aria-labelledby="t"`; overlay com `--z-overlay`,
  painel com `--z-modal`, `--shadow-lg`, `--radius-lg`.
- Foco entra no painel ao abrir (efeito único, dependência `[open]`), devolve ao
  gatilho ao fechar; Esc fecha; clique no overlay fecha; clique no painel não propaga.
- Entrada: `opacity` 0→1 + `translateY(8px)→0` em `--duration-slow`.
