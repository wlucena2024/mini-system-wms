# Acessibilidade — WCAG 2.2 AA (aplicável)

Acessibilidade é parte da definição de "pronto", não um extra. Mire WCAG 2.2 nível
AA no que for aplicável. Validação completa exige teste manual com tecnologia
assistiva e revisão especializada — faça o que é verificável no código e sinalize o
resto.

## Contraste

- Texto normal: razão ≥ **4.5:1** contra o fundo.
- Texto grande (≥ 18.66px bold ou 24px) e ícones/bordas significativas: ≥ **3:1**.
- Não comunique informação só por cor: status = cor **+** texto/ícone. Erro de campo
  = borda vermelha **+** mensagem.

## Teclado

- Tudo que funciona no mouse funciona no teclado: Tab/Shift+Tab navega, Enter/Espaço
  aciona, Esc fecha overlays, setas em menus/tabs/listas.
- Ordem de foco segue a ordem visual/lógica. Sem armadilhas de foco (exceto o trap
  intencional dentro de modal aberto).
- Modal: foco entra ao abrir, fica preso dentro, volta ao gatilho ao fechar.
- Evite `tabindex` positivo. Use elementos nativos focáveis (`button`, `a`, `input`).

## Foco visível

- `:focus-visible` sempre perceptível (anel `--color-ring`, ≥ 3:1 com o entorno).
- Nunca `outline: none` sem um substituto claro.

## Semântica HTML

- Use o elemento certo: `button` para ação, `a[href]` para navegação, `nav`, `main`,
  `header`, `ul/li`, `table/thead/tbody/th` para dados tabulares.
- Um `h1` por página; hierarquia de headings sem pular níveis.
- Landmarks: `nav aria-label`, `main`, `header`. Item de navegação atual com
  `aria-current="page"`.

## Labels e nomes acessíveis

- Todo input com `<label for>` (ou `aria-label`/`aria-labelledby`).
- Botão só com ícone precisa de `aria-label` descritivo ("Excluir produto X").
- Imagens informativas com `alt`; decorativas com `alt=""`.

## ARIA (só quando o nativo não basta)

- Combobox, menu, tabs, dialog, tooltip: siga os padrões do ARIA Authoring Practices.
  Não invente ARIA; HTML nativo correto vence ARIA improvisado.
- Feedback dinâmico: toasts de status em `aria-live="polite"` (`role="status"`);
  erros críticos em `role="alert"`.

## Formulários acessíveis

- Associe mensagens de erro ao campo (`aria-describedby`), marque inválidos com
  `aria-invalid="true"`.
- Agrupe campos relacionados com `fieldset`/`legend` quando fizer sentido.

## Movimento e mídia

- Respeite `prefers-reduced-motion`.
- Nada que pisque mais de 3x/s.

## Checklist rápido de a11y (rodar na validação)

1. Navego a tela inteira só com teclado?
2. O foco está sempre visível e em ordem lógica?
3. Contraste de texto e de elementos interativos passa (4.5:1 / 3:1)?
4. Todo controle tem nome acessível (label/aria-label)?
5. Status/erros não dependem só de cor?
6. Modal prende e devolve o foco; Esc fecha?
7. Estrutura semântica (headings, landmarks, tabelas) correta?
