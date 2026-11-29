# Ledger de movimentação agrupado por transacaoId

Adiciona um identificador de transação de negócio (`transacaoId`, UUID) a cada linha do livro-razão de estoque e um endpoint read-only `/api/movimentacoes` para consultar o ledger. O objetivo é rastreabilidade: todas as movimentações geradas por UMA operação (confirmar recebimento, criar pedido, expedir, cancelar) passam a compartilhar o mesmo `transacaoId`, e cada cancelamento recebe um id novo. A abordagem preserva o chokepoint de saldo existente — foram adicionadas sobrecargas de `MovimentacaoEstoqueService` que recebem o `UUID` explícito, enquanto as assinaturas antigas delegam gerando um UUID próprio por chamada. A exposição é feita por um record `MovimentacaoResponse`, sem vazar a entidade.

Watch for: o campo `transacaoId` é declarado `nullable=false` enquanto a geração de schema é `update` — em um banco já existente com linhas antigas, a coluna NOT NULL não é backfillada nem reforçada retroativamente pelo Hibernate `update` (possible, caveat operacional, não bloqueia este diff).

**Verdict**: APPROVED

## High-level view

O agrupamento por operação está correto em todos os quatro fluxos. Cada ponto de negócio (`RecebimentoService.aplicarConfirmacao`/`cancelar`, `PedidoService.criar`/`cancelar`, `ExpedicaoService.expedir`/`cancelar`) aloca um único `UUID.randomUUID()` no início da operação e o repassa a todas as movimentações daquele fluxo; cada ramo de cancelamento aloca seu próprio id novo. Isso casa exatamente com o requisito de "um transacaoId por operação, cancelamento gera novo".

O invariante de saldo e os alertas ficaram intactos. As novas sobrecargas do service apenas acrescentam o parâmetro `transacaoId` ao helper `gravar`; os guards de RESERVA (disponível ≥ 0) e SAIDA (físico ≥ 0), a avaliação de `alertaService.avaliar(...)` e o `lockProdutos` continuam idênticos no caminho que executa a mutação. As assinaturas antigas delegam para as novas, então existe um único caminho de escrita.

A superfície de API é aditiva. `MovimentacaoResponse` é um novo record e `transacaoId` só aparece ali; nenhum DTO ou endpoint pré-existente mudou de forma. O novo `MovimentacaoResource` é somente-leitura com filtros opcionais e ordenação por `dataHora` desc.

A única observação de risco é operacional: `transacao_id` NOT NULL sob `hibernate-orm.database.generation=update`. Para um schema novo não há problema; para um schema já populado, linhas pré-existentes não ganham valor e a restrição não é aplicada retroativamente.

<details>
<summary>Issues (1)</summary>

1. **transacaoId NOT NULL sob schema `update`** — a coluna é `nullable=false` mas a geração é `update`; em banco já populado as linhas antigas ficam sem valor e a restrição não é reforçada. Sem framework de migração no projeto, é um caveat operacional a documentar, não um bloqueio deste diff.

</details>

<details>
<summary>Details</summary>

### Propagação do transacaoId por operação

Cada serviço de negócio aloca o id uma vez e o repassa a todas as movimentações da operação:

```
Recebimento.confirmar  ─ aplicarConfirmacao: 1 UUID → N ENTRADA
Recebimento.cancelar   ─ (se CONFIRMADO): 1 UUID novo → N SAIDA compensatória
Pedido.criar           ─ 1 UUID → N RESERVA  (ou N SAIDA, baixa direta)
Pedido.cancelar        ─ 1 UUID novo → N LIBERACAO_RESERVA (ou N ENTRADA)
Expedicao.expedir      ─ (RESERVA): 1 UUID → por item {LIBERACAO_RESERVA, SAIDA}
Expedicao.cancelar     ─ (EXPEDIDO): 1 UUID novo → por item {ENTRADA, RESERVA|ENTRADA}
```

Em `ExpedicaoService.expedir`, o mesmo `transacaoId` cobre as duas movimentações de cada item (liberação da reserva + saída), o que é o comportamento desejado: toda a expedição é uma transação. Em `cancelar`, o id novo cobre o par ENTRADA+RESERVA (modo RESERVA) ou as ENTRADAs (baixa direta). O `UUID.randomUUID()` é alocado dentro do ramo `EXPEDIDO`, então o caminho PENDENTE (sem efeito de estoque) não gera id algum — consistente, pois não grava movimentação.

Um detalhe que confirma a semântica: as sobrecargas antigas de `MovimentacaoEstoqueService` geram `UUID.randomUUID()` por chamada. Se algum caller tivesse esquecido de usar a nova sobrecarga, cada item viraria uma transação separada. A revisão dos três serviços confirma que todos os laços passam o `transacaoId` explícito — nenhum caller de negócio usa a assinatura antiga.

### Invariante de saldo e alertas inalterados

As quatro novas sobrecargas são a implementação real; as antigas viraram wrappers que apenas injetam um UUID. No caminho de escrita:

- RESERVA: `dispAntes - quantidade < 0` → `SaldoInsuficienteException` (nada persistido); senão `saldoReservado += quantidade`, grava, e `alertaService.avaliar(produto, dispAntes, dispDepois)`.
- SAIDA: `saldoFisico - quantidade < 0` → exceção; senão `saldoFisico -= quantidade`, grava, avalia alerta.
- ENTRADA e LIBERACAO_RESERVA: sempre permitidas; LIBERACAO continua com o clamp `saldoReservado < 0 → 0`.

Nenhuma dessas regras foi tocada além do acréscimo do parâmetro ao `gravar`. O `lockProdutos` (prevenção de deadlock por ordenação de ids) permanece idêntico.

### Superfície de API e não-exposição da entidade

`MovimentacaoResponse` é um record com exatamente os campos pedidos (id, transacaoId, produtoId, produtoCodigo, produtoNome, tipo, quantidade, dataHora, origemTipo, origemId, origemNumero, observacao). O `from(...)` tem guarda de nulo no produto (`produto != null ? ... : null`), então uma linha órfã não quebra a serialização. A entidade `MovimentacaoEstoque` não é retornada em nenhum endpoint.

`MovimentacaoResource` expõe `GET /api/movimentacoes` com filtros opcionais `tipo`, `produtoId`, `transacaoId`, `inicio`, `fim`, `origemTipo`, e `GET /api/movimentacoes/{transacaoId}`. O repositório monta a query com placeholders posicionais (`?1`, `?2`, …) via índice crescente de parâmetros — sem concatenação de valores, sem risco de injeção. O filtro de data usa `inicio.atStartOfDay()` e `fim.plusDays(1).atStartOfDay()` com `<`, cobrindo o dia inteiro de `fim` (meia-aberto), coerente com a documentação do método.

### Entidade e índice

`MovimentacaoEstoque.transacaoId` é `@Column(name="transacao_id", nullable=false, columnDefinition="uuid")` com `@Index(name="idx_mov_transacao", columnList="transacao_id")` no `@Table`. Atende ao pedido (UUID, NOT NULL, indexado). O único ponto a sinalizar é que, sob `quarkus.hibernate-orm.database.generation=update`, adicionar uma coluna NOT NULL a uma tabela já populada normalmente falha ou é ignorada dependendo do dialeto — o Hibernate `update` não backfilla valores. Em ambiente novo (schema gerado do zero) não há problema; é um caveat de migração, não um defeito do diff. O projeto não tem framework de migração versionada, então isso fica como nota operacional.

### Cobertura de teste

`MovimentacaoTransacaoIdTest` cobre os dois invariantes centrais com fakes puros (sem container): (a) a sobrecarga com `transacaoId` preserva o id em todas as movimentações da operação; (b) a assinatura antiga gera um id não-nulo e distinto por chamada. `MovimentacaoEstoqueServiceTest` (existente) segue passando, cobrindo o invariante de saldo.

Não testado: a propagação de um único `transacaoId` end-to-end dentro de cada serviço de negócio (`RecebimentoService`/`PedidoService`/`ExpedicaoService`) não tem teste unitário próprio — a garantia atual é por inspeção de código. Os filtros do `MovimentacaoEstoqueRepository.buscar` (combinações de parâmetros, limites de data) também não têm cobertura; dependem dos testes de integração `WmsResourceTest`, que são pulados sem PostgreSQL. Isso não bloqueia, mas é a lacuna de verificação mais relevante.

### Dependências, datasource e frontend

Nenhuma dependência nova é introduzida: tudo usa `java.util.UUID`, Panache e JAX-RS já presentes. `application.properties` (datasource, CORS, OpenAPI) não foi alterado. Nada em `frontend/` foi tocado por esta mudança de backend.

### Verificação de build (herdada, não re-rodada)

Conforme `verificacao.md`: `mvnw clean compile` (JDK 21) e `mvnw test -Dtest=MovimentacaoTransacaoIdTest,MovimentacaoEstoqueServiceTest` passaram (exit 0); os `.class` correspondentes existem em `target/classes`. Não re-rodei o build nem as suítes, conforme instruído.

</details>

<details>
<summary>Arquivos alterados</summary>

- `entity/MovimentacaoEstoque.java` — novo campo `transacaoId` (UUID, NOT NULL) + índice `idx_mov_transacao`.
- `service/MovimentacaoEstoqueService.java` — 4 novas sobrecargas com `UUID transacaoId`; antigas delegam; `gravar` grava o id.
- `service/RecebimentoService.java` — 1 transacaoId por confirmação; id novo no cancelamento.
- `service/PedidoService.java` — 1 transacaoId por criação; id novo no cancelamento.
- `service/ExpedicaoService.java` — 1 transacaoId por expedição; id novo no cancelamento.
- `repository/MovimentacaoEstoqueRepository.java` — `buscar(...)` com filtros opcionais e `listarPorTransacao(...)`.
- `api/dto/movimentacao/MovimentacaoResponse.java` — novo record com `from(...)` e guarda de nulo.
- `resource/MovimentacaoResource.java` — novo endpoint read-only `/api/movimentacoes`.
- `test/.../MovimentacaoTransacaoIdTest.java` — novo teste do agrupamento por transação.

</details>
