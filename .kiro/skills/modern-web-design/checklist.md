# Checklist de validação (obrigatório antes de concluir)

Uma tela **não está pronta** só porque compila. Antes de declarar concluído, rode
esta revisão. Se algum item falhar, corrija antes de entregar.

## Qualidade visual

1. [ ] **Hierarquia** — o olho sabe na hora o que é título, ação principal e apoio?
2. [ ] **Espaçamento** — consistente e vindo da escala base-4? Sem valores aleatórios?
3. [ ] **Equilíbrio** — elementos alinhados a uma grade, sem "sobras" desalinhadas?
4. [ ] **Tipografia** — escala e pesos corretos? Corpo legível? Sem muitos tamanhos?
5. [ ] **Cor** — contraste suficiente? No máximo 1 destaque além da primária? Cor
       com propósito (não decorativa)?
6. [ ] **Consistência** — mesmos componentes/tokens das outras telas? Nada "fora do
       padrão" do app?
7. [ ] **Profissional** — parece produto SaaS (Linear/Stripe), não template de IA?
8. [ ] **Sem excesso** — nenhum card/sombra/gradiente/arredondamento desnecessário?

## Experiência e estados

9.  [ ] **Intuitivo** — o fluxo é óbvio? Ação primária clara e única?
10. [ ] **Estados** — loading (skeleton), vazio (com CTA), erro (com retry) e sucesso
        implementados?
11. [ ] **Feedback** — toda interação responde? Ações longas mostram loading? Sucesso
        confirma?
12. [ ] **Prevenção de erro** — ações inválidas para o estado atual estão escondidas/
        desabilitadas? Operações destrutivas pedem confirmação?
13. [ ] **Mensagens** — erros humanos e acionáveis (nada de "Erro 500" cru)?

## Responsividade

14. [ ] Funciona em ~375px (mobile), ~768px (tablet) e ≥1280px (desktop)?
15. [ ] Navegação adapta (drawer/colapso)? Tabelas têm estratégia para telas pequenas?
16. [ ] Nada corta, sobrepõe ou vaza? Alvos de toque confortáveis no mobile (≥40px)?

## Acessibilidade (ver accessibility.md)

17. [ ] Navegável 100% por teclado, foco visível e em ordem lógica?
18. [ ] Contraste passa (4.5:1 texto / 3:1 ícones-bordas)?
19. [ ] Controles com nome acessível; status não dependem só de cor?
20. [ ] Semântica HTML correta; modal prende/devolve foco; `prefers-reduced-motion`?

## Técnico

21. [ ] Sem CSS duplicado; valores vindos de tokens/variáveis CSS?
22. [ ] Componentes reutilizados (não reinventados)? Lógica separada da apresentação?
23. [ ] Nenhuma dependência nova sem necessidade? Stack do projeto preservada?
24. [ ] **Regras de negócio e funcionalidades intactas** (refator visual não removeu
        nem alterou comportamento)?
25. [ ] Build/compilação passa e a aplicação roda sem erros no console?

> Dica: ao finalizar uma UI, verifique de fato (browser/DevTools, inspeção de DOM e
> de estilos computados, screenshots em larguras diferentes). "Ler o código e achar
> que está ok" não é validação.
