# UX e microinterações

Interface bonita que não funciona é falha. Toda tela entrega uma **experiência**.

## Princípios de UX

- **Clareza de ação**: a ação primária é óbvia e única por contexto. Ações
  secundárias/perigosas ficam visualmente subordinadas.
- **Feedback imediato**: toda interação responde (hover, clique, envio). Ação que
  demora mostra loading; ação concluída mostra confirmação (toast/estado).
- **Prevenção de erro**: desabilite ou esconda o que não é permitido no estado atual
  (ex.: não mostrar "cancelar" num pedido já expedido). Valide antes de enviar.
  Confirme operações destrutivas/irreversíveis.
- **Mensagens úteis**: erro diz o que aconteceu e o que fazer, em linguagem humana —
  nunca "Erro 500" cru. Mapeie erros da API para mensagens claras; em validação,
  aponte o campo.
- **Menos cliques**: defaults sensatos, foco no primeiro campo, Enter envia formulário,
  ações em lote quando fizer sentido. Não faça o usuário repetir trabalho.
- **Reversibilidade** quando possível: "desfazer" em toast é melhor que um diálogo de
  confirmação para ações leves.

## Estados que toda tela com dados precisa ter

`loading` (skeleton), `vazio` (empty state com CTA), `erro` (mensagem + retry),
`sucesso/normal`, e os casos extremos (1 item, muitos itens, texto longo). Projete os
cinco; não só o "caminho feliz".

## Microinterações (discretas e funcionais)

- Hover: mudança sutil de fundo/borda em `--duration-fast`.
- Foco: anel visível `--color-ring` (teclado). Nunca remova outline sem substituto.
- Clique: leve "press" (scale 0.98 ou mudança de tom) — opcional, curto.
- Modal/drawer: fade + scale/slide curto (`--duration-slow`).
- Toast: slide/fade de entrada e saída.
- Skeleton: shimmer lento e sutil.
- Transição de rota: fade curto do conteúdo, mantendo o shell estável.

Regra de ouro: animação serve à compreensão (de onde veio, para onde foi, o que
mudou). Em ferramentas usadas o dia todo (WMS/ERP), **menos é mais** — nada de
animação longa bloqueando a tarefa.

## prefers-reduced-motion

Sempre respeite. Reduza/!remova transições e animações quando o usuário pediu menos
movimento (o bloco já está em `design-system.md`). Nada deve depender exclusivamente
de animação para ser compreendido.

## Formulários (onde a UX mais falha)

- Label sempre visível; placeholder não substitui label.
- Validação no blur/submit, não a cada tecla (evite "gritar" enquanto digita).
- Erro ancorado ao campo + resumo no topo se forem muitos.
- Botão de envio mostra `loading` e fica desabilitado durante o request (evita
  duplo envio).
- Preserve o que o usuário digitou em caso de erro de servidor.
