# Implementation Plan — Log de Movimentação de Estoque agrupado por transação

Escopo: BACKEND Quarkus em `c:\mini-system-wms\backend`. Evoluir o ledger `MovimentacaoEstoque` com um `transacaoId` (UUID) que agrupa todas as movimentações geradas por UMA operação de negócio, e expor o ledger via um novo endpoint REST somente-leitura com filtros. NÃO tocar `frontend/`, NÃO rodar git, NÃO adicionar dependências, NÃO alterar datasource.

## Decisões de design (com rationale)

- **Tipo do campo**: `java.util.UUID` em `MovimentacaoEstoque.transacaoId`, mapeado como `@Column(name = "transacao_id", nullable = false, columnDefinition = "uuid")`. Rationale: o driver PostgreSQL + Hibernate mapeia `UUID` nativamente para o tipo `uuid` do Postgres; é mais limpo e type-safe que String, e `database.generation=update` adiciona a coluna automaticamente ao subir.
- **Índice**: `@Table(indexes = @Index(name = "idx_mov_transacao", columnList = "transacao_id"))` para a consulta por transação. Rationale: o filtro/consulta por `transacaoId` precisa ser eficiente; `update` cria o índice.
- **Propagação do UUID**: gerar o UUID UMA vez no início de cada método de operação de negócio (RecebimentoService.aplicarConfirmacao/cancelar, PedidoService.criar/cancelar, ExpedicaoService.expedir/cancelar) e passá-lo adiante via NOVA sobrecarga dos métodos do `MovimentacaoEstoqueService` que recebe `UUID transacaoId`. Rationale: a instrução recomenda explicitamente gerar o UUID uma vez por operação em vez de cada movimentação gerar o seu; isso garante que todas as movimentações de uma operação compartilhem o mesmo id. Cancelamento gera seu PRÓPRIO UUID novo (é outra operação de negócio).
- **Compatibilidade**: manter as 4 assinaturas antigas (`registrarEntrada/registrarSaida/registrarReserva/liberarReserva` sem `transacaoId`) como overloads que geram um UUID próprio e delegam à nova versão. Rationale: evita quebrar qualquer chamador atual/futuro e mantém o diff mínimo; o helper privado `gravar` passa a receber o UUID. (Após ajustar os 3 services para usar a nova sobrecarga, as antigas ficam sem chamadores de produção, mas são mantidas por compatibilidade e porque o teste unitário atual as usa.)
- **Não expor a entidade**: novo record `MovimentacaoResponse` em `api/dto/movimentacao/`, com mapper estático `from(...)`, seguindo o padrão de `PedidoResponse`/`RecebimentoResponse`.
- **Filtros no service + repository Panache**: construir a query dinamicamente no repository (padrão já usado em `PedidoService.listar`), ordenando por `dataHora desc`. Rationale: reaproveita um padrão existente no projeto, sem introduzir Criteria API.
- **Filtro de data**: `inicio`/`fim` são `LocalDate` mas a coluna é `LocalDateTime`; comparar com `dataHora >= inicio.atStartOfDay()` e `dataHora < fim.plusDays(1).atStartOfDay()` para incluir o dia inteiro de `fim`. Rationale: evita perder movimentações do próprio dia `fim` por causa da parte de hora.

## Arquivos a criar
- `src/main/java/mini/system/wms/api/dto/movimentacao/MovimentacaoResponse.java`
- `src/main/java/mini/system/wms/resource/MovimentacaoResource.java`
- `src/test/java/mini/system/wms/service/MovimentacaoTransacaoIdTest.java` (teste unitário puro, sem container)

## Arquivos a modificar
- `src/main/java/mini/system/wms/entity/MovimentacaoEstoque.java`
- `src/main/java/mini/system/wms/service/MovimentacaoEstoqueService.java`
- `src/main/java/mini/system/wms/repository/MovimentacaoEstoqueRepository.java`
- `src/main/java/mini/system/wms/service/RecebimentoService.java`
- `src/main/java/mini/system/wms/service/PedidoService.java`
- `src/main/java/mini/system/wms/service/ExpedicaoService.java`

## Comandos de build/test (JDK 21 obrigatório; PowerShell usa `;`)
A partir de `c:\mini-system-wms\backend`:
- Build: `$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.11"; .\mvnw.cmd -q clean compile`
- Testes: `$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.11"; .\mvnw.cmd -q test`
- Teste de uma classe: `$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.11"; .\mvnw.cmd -q test -Dtest=MovimentacaoTransacaoIdTest`

Observação: os testes de integração (`WmsResourceTest`) só rodam se houver PostgreSQL acessível (`@EnabledIf("databaseReachable")`); sem banco eles são PULADOS (não falham). Os testes unitários puros são o gate obrigatório.

---

# Implementation Plan

- [ ] 1. Adicionar o campo `transacaoId` (UUID, NOT NULL, indexado) na entidade `MovimentacaoEstoque`.
      Adicionar `import java.util.UUID;` e o atributo público `transacaoId` com `@Column(name = "transacao_id", nullable = false, columnDefinition = "uuid")`. Adicionar o índice na anotação `@Table`: `@Table(name = "movimentacao_estoque", indexes = @Index(name = "idx_mov_transacao", columnList = "transacao_id"))` (importar `jakarta.persistence.Index`). Não alterar os demais campos.
      Files: src/main/java/mini/system/wms/entity/MovimentacaoEstoque.java
      Verify: `$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.11"; .\mvnw.cmd -q clean compile` compila sem erros.

- [ ] 2. Em `MovimentacaoEstoqueService`, adicionar as 4 sobrecargas que recebem `UUID transacaoId` e fazer o helper `gravar` gravar o id; manter as 4 assinaturas antigas como overloads que geram um UUID próprio e delegam.
      Assinaturas exatas das novas sobrecargas (todas `@Transactional`, mesmo corpo das atuais, apenas repassando o `transacaoId` ao `gravar`):
      ```java
      public MovimentacaoEstoque registrarEntrada(Long produtoId, int quantidade, OrigemDocumento origemTipo, Long origemId, String origemNumero, String observacao, UUID transacaoId)
      public MovimentacaoEstoque registrarReserva(Long produtoId, int quantidade, OrigemDocumento origemTipo, Long origemId, String origemNumero, String observacao, UUID transacaoId)
      public MovimentacaoEstoque registrarSaida(Long produtoId, int quantidade, OrigemDocumento origemTipo, Long origemId, String origemNumero, String observacao, UUID transacaoId)
      public MovimentacaoEstoque liberarReserva(Long produtoId, int quantidade, OrigemDocumento origemTipo, Long origemId, String origemNumero, String observacao, UUID transacaoId)
      ```
      As 4 assinaturas ANTIGAS (sem `transacaoId`) passam a apenas delegar: `return registrarEntrada(produtoId, quantidade, origemTipo, origemId, origemNumero, observacao, UUID.randomUUID());` (idem para as outras três). A lógica de invariante de saldo e os `alertaService.avaliar(...)` ficam na versão NOVA (com `transacaoId`); a antiga só delega. Alterar a assinatura do helper privado para `gravar(Produto produto, TipoMovimentacao tipo, int quantidade, OrigemDocumento origemTipo, Long origemId, String origemNumero, String observacao, UUID transacaoId)` e atribuir `mov.transacaoId = transacaoId;`. Adicionar `import java.util.UUID;`. Não alterar `lockProdutos`.
      Files: src/main/java/mini/system/wms/service/MovimentacaoEstoqueService.java
      Depends on: item 1.
      Verify: `$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.11"; .\mvnw.cmd -q test -Dtest=MovimentacaoEstoqueServiceTest` — os testes unitários existentes (que usam as assinaturas antigas) continuam passando.

- [ ] 3. Propagar um `transacaoId` único por operação em `RecebimentoService`.
      Em `aplicarConfirmacao(Recebimento entity)`: criar `UUID transacaoId = UUID.randomUUID();` antes do loop e passá-lo em cada `registrarEntrada(..., transacaoId)` (todos os itens da MESMA confirmação compartilham o id). Em `cancelar(Long id)`: criar um NOVO `UUID transacaoId = UUID.randomUUID();` dentro do bloco `if (entity.status == CONFIRMADO)` e passá-lo em cada `registrarSaida(..., transacaoId)`. Adicionar `import java.util.UUID;`.
      Files: src/main/java/mini/system/wms/service/RecebimentoService.java
      Depends on: item 2.
      Verify: `$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.11"; .\mvnw.cmd -q clean compile` compila sem erros.

- [ ] 4. Propagar um `transacaoId` único por operação em `PedidoService`.
      Em `criar(...)`: criar `UUID transacaoId = UUID.randomUUID();` antes dos loops de RESERVA/SAIDA e passá-lo em cada `registrarReserva(..., transacaoId)` / `registrarSaida(..., transacaoId)` (as 2+ movimentações do mesmo pedido compartilham o id). Em `cancelar(...)`: criar um NOVO `UUID transacaoId = UUID.randomUUID();` após o lock e passá-lo em cada `liberarReserva(..., transacaoId)` / `registrarEntrada(..., transacaoId)`. `importarCsv` não grava movimentações diretamente (delega a `criar`), então não precisa de mudança. Adicionar `import java.util.UUID;`.
      Files: src/main/java/mini/system/wms/service/PedidoService.java
      Depends on: item 2.
      Verify: `$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.11"; .\mvnw.cmd -q clean compile` compila sem erros.

- [ ] 5. Propagar um `transacaoId` único por operação em `ExpedicaoService`.
      Em `expedir(Long id)`: criar `UUID transacaoId = UUID.randomUUID();` antes do loop de itens; passá-lo em CADA `liberarReserva(..., transacaoId)` e `registrarSaida(..., transacaoId)` daquela expedição (as LIBERACAO_RESERVA + SAIDA de todos os itens compartilham o MESMO id). Em `cancelar(Long id)`: criar um NOVO `UUID transacaoId = UUID.randomUUID();` dentro do bloco `if (entity.status == EXPEDIDO)` (antes dos loops dos dois ramos RESERVA/BAIXA_DIRETA) e passá-lo em cada `registrarEntrada(..., transacaoId)` / `registrarReserva(..., transacaoId)`. Adicionar `import java.util.UUID;`.
      Files: src/main/java/mini/system/wms/service/ExpedicaoService.java
      Depends on: item 2.
      Verify: `$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.11"; .\mvnw.cmd -q clean compile` compila sem erros.

- [ ] 6. Adicionar os métodos de consulta com filtros no `MovimentacaoEstoqueRepository` (Panache).
      Adicionar um método `List<MovimentacaoEstoque> buscar(TipoMovimentacao tipo, Long produtoId, UUID transacaoId, LocalDate inicio, LocalDate fim, OrigemDocumento origemTipo)` que monta dinamicamente a cláusula (padrão de `PedidoService.listar`: `StringBuilder` + `List<Object> params` + `?N` posicionais), todos os filtros opcionais (ignorar os nulos). Mapear: `tipo` -> `tipo = ?`, `produtoId` -> `produto.id = ?`, `transacaoId` -> `transacaoId = ?`, `origemTipo` -> `origemTipo = ?`, `inicio` -> `dataHora >= ?` com `inicio.atStartOfDay()`, `fim` -> `dataHora < ?` com `fim.plusDays(1).atStartOfDay()`. Ordenar por `dataHora desc` (ex.: usar `find(query + " order by dataHora desc", params...).list()`; se nenhum filtro, usar `listAll(Sort.by("dataHora", Sort.Direction.Descending))`). Adicionar um método `List<MovimentacaoEstoque> listarPorTransacao(UUID transacaoId)` que retorna `find("transacaoId = ?1 order by dataHora desc", transacaoId).list()`. Importar os enums, `java.time.LocalDate`, `java.util.List`, `java.util.UUID`, e `io.quarkus.panache.common.Sort` se usado.
      Files: src/main/java/mini/system/wms/repository/MovimentacaoEstoqueRepository.java
      Depends on: item 1.
      Verify: `$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.11"; .\mvnw.cmd -q clean compile` compila sem erros.

- [ ] 7. Criar o record `MovimentacaoResponse` em `api/dto/movimentacao/` com mapper `from(MovimentacaoEstoque)`.
      Campos (na ordem): `Long id`, `UUID transacaoId`, `Long produtoId`, `String produtoCodigo`, `String produtoNome`, `TipoMovimentacao tipo`, `int quantidade`, `LocalDateTime dataHora`, `OrigemDocumento origemTipo`, `Long origemId`, `String origemNumero`, `String observacao`. O `from` lê `entity.produto` com guarda de nulo para `produtoId/produtoCodigo/produtoNome` (padrão de `PedidoResponse.from`). Importar `java.time.LocalDateTime`, `java.util.UUID`, os dois enums e `mini.system.wms.entity.MovimentacaoEstoque`.
      Files: src/main/java/mini/system/wms/api/dto/movimentacao/MovimentacaoResponse.java
      Depends on: item 1.
      Verify: `$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.11"; .\mvnw.cmd -q clean compile` compila sem erros.

- [ ] 8. Criar o `MovimentacaoResource` em `/api/movimentacoes` com a listagem filtrada e a consulta por transação.
      Seguir o padrão de `PedidoResource` (`@Path("/api/movimentacoes")`, `@Produces(MediaType.APPLICATION_JSON)`, `@Tag(name = "Movimentações")`, injeção de `MovimentacaoEstoqueRepository` por construtor). Método `GET` `listar` com `@QueryParam`s opcionais: `tipo` (TipoMovimentacao), `produtoId` (Long), `transacaoId` (UUID), `inicio` (LocalDate), `fim` (LocalDate), `origemTipo` (OrigemDocumento); chama `repository.buscar(...)` e mapeia com `MovimentacaoResponse::from`; anotar com `@Operation(summary = "Lista movimentações do ledger com filtros opcionais, ordenadas por dataHora desc")`. Método `GET @Path("/{transacaoId}")` `listarPorTransacao(@PathParam("transacaoId") UUID transacaoId)` que chama `repository.listarPorTransacao(...)` e mapeia para `List<MovimentacaoResponse>`; `@Operation(summary = "Lista todas as movimentações de uma transação")`. A injeção direta do repository no resource é aceitável aqui (consulta read-only, sem regra de negócio); se o revisor preferir uma camada de service, extrair um `MovimentacaoConsultaService` fino — decisão do implementador, mas o default é injetar o repository.
      Files: src/main/java/mini/system/wms/resource/MovimentacaoResource.java
      Depends on: itens 6 e 7.
      Verify: `$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.11"; .\mvnw.cmd -q clean compile` compila sem erros.

- [ ] 9. Adicionar teste unitário puro garantindo o invariante "mesma operação -> mesmo transacaoId; operações distintas -> ids distintos".
      Criar `MovimentacaoTransacaoIdTest` reaproveitando os fakes do `MovimentacaoEstoqueServiceTest` (`FakeProdutoRepository`, `FakeMovimentacaoRepository`, `AlertaEstoqueService` no-op). Casos: (a) chamar a sobrecarga nova `registrarEntrada(..., transacaoId)` duas vezes com o MESMO `transacaoId` e assertar que ambas as movimentações persistidas têm o mesmo `transacaoId`; (b) chamar a assinatura ANTIGA duas vezes e assertar que os `transacaoId` são não-nulos e diferentes entre si (cada chamada gera o seu). Isto cobre, em nível de unidade, a regra de agrupamento sem exigir banco.
      Files: src/test/java/mini/system/wms/service/MovimentacaoTransacaoIdTest.java
      Depends on: item 2.
      Verify: `$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.11"; .\mvnw.cmd -q test -Dtest=MovimentacaoTransacaoIdTest` — todos os novos testes passam.

- [ ] 10. Verificação final de regressão: build limpo + suíte de testes completa.
      Nenhuma mudança de código neste item; apenas rodar a suíte inteira e confirmar que nada quebrou (unitários obrigatórios; integração pulada sem banco). Confirmar também que os contratos existentes não mudaram além do aditivo `transacaoId` (os responses de pedido/recebimento/expedição NÃO foram alterados).
      Files: (nenhum)
      Verify: `$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.11"; .\mvnw.cmd -q clean test` — BUILD SUCCESS; todos os testes unitários passam.

## Confirmação sobre a tela de Estoque (item 3 da tarefa)
`GET /api/produtos` JÁ retorna `saldoFisico`, `saldoReservado`, `saldoDisponivel` e `estoqueMinimo` no `ProdutoResponse` (confirmado: `saldoDisponivel = saldoFisico - saldoReservado` é calculado no mapper; os testes `ac2_ac3...` do `WmsResourceTest` validam esses três campos). Portanto a tela de Estoque do frontend usa o endpoint de produtos existente — NÃO é necessário nenhum endpoint novo de saldo. O único backend que faltava é o log de movimentação acima.

## Lacunas / assunções
- O frontend atual não lê `transacaoId`; não foi adicionado aos responses existentes (aditivo opcional declinado para manter o diff mínimo e os contratos intactos). Apenas o novo `MovimentacaoResponse` expõe `transacaoId`.
- A coluna `transacao_id` é `NOT NULL`. Como o ledger é append-only e não há dados legados mencionados, assume-se ausência de linhas pré-existentes sem o campo; se houver, `generation=update` não preenche retroativamente — nesse caso as linhas antigas precisariam de um preenchimento manual, fora do escopo desta tarefa.
