# Implementation Plan — WMS Domain Layer (Quarkus backend)

Source of truth: `design.md` (AC-1..AC-16, package map §2.13). This plan sequences implementation only; it does NOT redesign. All paths are under `c:\mini-system-wms\backend\src\main\java\mini\system\wms`. Base package `mini.system.wms`.

## Build / verify environment (use for EVERY verification step)
PowerShell on Windows. Separator is `;`, never `&&`. Default `java` is Java 8; a Maven run MUST set JDK 21 first:
```
$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.11"; cd c:\mini-system-wms\backend; .\mvnw.cmd clean compile
```
Tests: `$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.11"; cd c:\mini-system-wms\backend; .\mvnw.cmd test`
`@QuarkusTest` integration tests need a reachable Postgres (`wms_db`/`wms_user`/`mara3595`) OR Dev Services (Docker). If neither is available in this environment, the compile + pure-JUnit unit tests are the hard gate; note any skipped `@QuarkusTest` as an environment limitation. Do NOT edit `application.properties`. No new dependencies (see §2.14).

## Ordering principle
enums → entities → repositories → exceptions/mappers → DTOs → services → resources. Each numbered item must leave the project compiling. DTOs for a use case can be authored just before the service that needs them; the order below keeps a buildable state at every step.

---

- [ ] 1. Create all enums in `entity/enums/`.
      `TipoMovimentacao`(ENTRADA, SAIDA, RESERVA, LIBERACAO_RESERVA), `OrigemDocumento`(RECEBIMENTO, PEDIDO, EXPEDICAO, AJUSTE), `StatusRecebimento`(RASCUNHO, CONFIRMADO, CANCELADO), `TipoPedido`(FISICO, VIRTUAL), `StatusPedido`(RESERVADO, BAIXADO, EXPEDIDO, CANCELADO — NO ABERTO), `ModoBaixa`(RESERVA, BAIXA_DIRETA), `StatusExpedicao`(PENDENTE, EXPEDIDO, CANCELADO), `AreaEstrategia`(ESTOQUE, PEDIDO, RECEBIMENTO, EXPEDICAO).
      Files: `entity/enums/TipoMovimentacao.java`, `OrigemDocumento.java`, `StatusRecebimento.java`, `TipoPedido.java`, `StatusPedido.java`, `ModoBaixa.java`, `StatusExpedicao.java`, `AreaEstrategia.java`.
      Verify: `.\mvnw.cmd clean compile` succeeds.

- [ ] 2. Create all JPA entities in `entity/` per §2.1. Long IDENTITY ids; `@Enumerated(STRING)` on every enum field; int quantities; `LocalDate data`/`LocalDateTime dataHora`.
      Key points: `UnidadeMedida`(sigla `@Column(unique=true)`, ativo default true); `Produto`(codigo unique, `@ManyToOne UnidadeMedida`, estoqueMinimo int, saldoFisico=0, saldoReservado=0, ativo — NO stored saldoDisponivel); `MovimentacaoEstoque`(append-only; produto, tipo, quantidade, dataHora, origemTipo, origemId nullable, origemNumero nullable, observacao); `Recebimento`+`RecebimentoItem`(`@OneToMany cascade=ALL orphanRemoval=true`); `Pedido`(numero unique, tipo, plataforma nullable, numeroExterno nullable, cliente, data, status, `modoBaixa` snapshot, itens)+`PedidoItem`; `Expedicao`(`@OneToOne @JoinColumn(name="pedido_id", unique=true) Pedido` — schema-level one-per-pedido, resolves NIT-1 part A); `AlertaEstoque`(produto, saldoNoMomento, estoqueMinimo, dataHora, lido default false); strategy singletons `EstrategiaEstoque`(estoqueMinimoPadrao=1, alertaBaixoEstoqueAtivo=true), `EstrategiaPedido`(modoBaixa=RESERVA, prefixoFisico="LJ", prefixoVirtual="PV", numeroInicialFisico/Virtual=1000, incremento=1, numeracaoAutomaticaAtiva=true), `EstrategiaRecebimento`(autoConfirmar=false), `EstrategiaExpedicao`(observacoes only — NO stock-mode flag, per MEDIUM-2).
      Files: `entity/UnidadeMedida.java`, `Produto.java`, `MovimentacaoEstoque.java`, `Recebimento.java`, `RecebimentoItem.java`, `Pedido.java`, `PedidoItem.java`, `Expedicao.java`, `AlertaEstoque.java`, `EstrategiaEstoque.java`, `EstrategiaPedido.java`, `EstrategiaRecebimento.java`, `EstrategiaExpedicao.java`.
      Verify: `.\mvnw.cmd clean compile` succeeds (entities valid; Hibernate metamodel builds at test/run time).

- [ ] 3. Create repositories in `repository/` as `@ApplicationScoped implements PanacheRepository<T>` per §2.2.
      `UnidadeMedidaRepository`(findBySigla); `ProdutoRepository`(findByCodigo, `findByIdForUpdate(Long)` using `getEntityManager().find(Produto.class, id, LockModeType.PESSIMISTIC_WRITE)`, findLowStock = products where `(saldoFisico - saldoReservado) <= estoqueMinimo` and ativo); `MovimentacaoEstoqueRepository`; `RecebimentoRepository`; `PedidoRepository`(existsByNumero, `maxNumeroForPrefix(String prefixo)`, `countByTipoAndPeriodo(inicio,fim)` grouped by tipo filtering `status IN (RESERVADO,BAIXADO,EXPEDIDO)` — excludes CANCELADO, resolves report part of NIT-3/FR-11); `ExpedicaoRepository`(findByPedidoId); `AlertaEstoqueRepository`(findUnread); one repo per strategy entity (`EstrategiaEstoqueRepository`, `EstrategiaPedidoRepository`, `EstrategiaRecebimentoRepository`, `EstrategiaExpedicaoRepository`).
      Files: the 11 repository classes above under `repository/`.
      Verify: `.\mvnw.cmd clean compile` succeeds.

- [ ] 4. Create the exception layer in `exception/` per §2.9.
      Exceptions: `BusinessException`(base, →422), `SaldoInsuficienteException extends BusinessException`, `ConflictException`(→409), `EntityNotFoundException`(→404). `ErrorResponse` record `{int status, String error, String message, String timestamp, String path, List<Violation> violations}` with nested `Violation(String field, String message)`; shared builder/factory. Mappers (`@Provider ExceptionMapper`): `BusinessExceptionMapper`(422), `ConflictExceptionMapper`(409), `NotFoundExceptionMapper`(404), `ValidationExceptionMapper implements ExceptionMapper<jakarta.validation.ConstraintViolationException>` returning **422** with `violations` (leaf property path as `field`) — overrides RESTEasy Reactive's built-in 400 mapper (AC-14/NFR-4), and `FallbackExceptionMapper implements ExceptionMapper<Throwable>` → 500 generic body, no stack leak, logged at ERROR.
      FINDING MEDIUM-1 resolution (lock contention → 409): `FallbackExceptionMapper` must, BEFORE returning 500, unwrap the full cause chain; if any cause is a `java.sql.SQLException` whose SQLState is `40P01` (deadlock) or `55P03` (lock_not_available), return **409** with the uniform body ("operação concorrente, tente novamente"). Add a comment that lock-timeout→409 only fires if the DB has `lock_timeout`/`statement_timeout` configured (otherwise a contended lock blocks); `application.properties` stays unchanged. Do NOT rely on catching `PessimisticLockException`/`LockTimeoutException` in services as the primary mechanism.
      Files: `exception/BusinessException.java`, `SaldoInsuficienteException.java`, `ConflictException.java`, `EntityNotFoundException.java`, `ErrorResponse.java`, `exception/BusinessExceptionMapper.java`, `ConflictExceptionMapper.java`, `NotFoundExceptionMapper.java`, `ValidationExceptionMapper.java`, `FallbackExceptionMapper.java`.
      Verify: `.\mvnw.cmd clean compile` succeeds.

- [ ] 5. Create DTO records under `api.dto.*` per §2.8/§2.13, request/response separated, Bean Validation on requests, static `from(...)` factories on responses. NEVER expose JPA entities.
      `api/dto/cadastroUnidade/`: `CadastroUnidadeRequest`(sigla `@NotBlank @Size(max=10)`, descricao, ativo), `UnidadeResponse`.
      `api/dto/cadastroProduto/`: `CadastroProdutoRequest`(codigo `@NotBlank`, nome `@NotBlank`, descricao, unidadeMedidaId `@NotNull`, `estoqueMinimo` as **nullable `Integer` with `@PositiveOrZero`** — resolves NIT-2), `ProdutoResponse`(+ computed `saldoDisponivel=saldoFisico-saldoReservado`, plus saldoFisico, saldoReservado).
      `api/dto/recebimento/`: `CadastroRecebimentoRequest`(+ item record: produtoId `@NotNull`, quantidade `@Positive`; itens `@NotEmpty @Valid`), `RecebimentoResponse`.
      `api/dto/pedido/`: `CadastroPedidoRequest`(enumerate per §2.8: tipo `@NotNull TipoPedido`, cliente, plataforma nullable, numeroExterno nullable, itens `@NotEmpty @Valid` of produtoId `@NotNull`+quantidade `@Positive`; NO `numero` field — phase always auto-numbers, NIT-3), `PedidoResponse`, `ImportarCsvResult(boolean sucesso, Long pedidoId, String numero, int linhasProcessadas, List<ErroLinha> erros)` + `ErroLinha(int linha, String mensagem)`, `RelatorioPedidoResponse(long qtdFisico, long totalUnidadesFisico, long qtdVirtual, long totalUnidadesVirtual, LocalDate inicio, LocalDate fim)`.
      `api/dto/expedicao/`: `CadastroExpedicaoRequest`(pedidoId `@NotNull`, transportadora, observacao), `ExpedicaoResponse`.
      `api/dto/estrategia/`: `EstrategiaEstoqueDto`, `EstrategiaPedidoDto`, `EstrategiaRecebimentoDto`, `EstrategiaExpedicaoDto`(observacoes only) — used for both GET and PUT.
      `api/dto/alerta/`: `AlertaResponse`, `ProdutoBaixoEstoqueResponse`.
      Files: the records listed above under their subpackages.
      Verify: `.\mvnw.cmd clean compile` succeeds.

- [ ] 6. Create `EstrategiaService` and `MovimentacaoEstoqueService` + `AlertaEstoqueService` in `service/` (the stock core). All mutating methods `@Transactional`.
      `EstrategiaService`: `get(area)`/`update(area,dto)` for the four areas; lazily initialize each singleton (fixed id=1) with design defaults on first read.
      `MovimentacaoEstoqueService` (single chokepoint, §2.3/§2.4): `registrarEntrada/registrarReserva/registrarSaida/liberarReserva` each (a) lock the Produto via `ProdutoRepository.findByIdForUpdate` (PESSIMISTIC_WRITE), (b) enforce invariant A-1 (RESERVA blocked if `saldoDisponivel<0`, SAIDA blocked if `saldoFisico<0`) throwing `SaldoInsuficienteException` (422) with nothing persisted (AC-7), (c) update denormalized balances, (d) persist ledger row, (e) for RESERVA/SAIDA call `AlertaEstoqueService.avaliar(produto, dispAntes, dispDepois)`. Plus `lockProdutos(List<Long> idsOrdenadosAsc)` helper that locks in ascending id order (deadlock avoidance, MEDIUM-1 primary defense).
      `AlertaEstoqueService.avaliar(produto, dispAntes, dispDepois)`: insert ONE AlertaEstoque only on threshold crossing (`dispAntes > estoqueMinimo && dispDepois <= estoqueMinimo`) and only if ESTOQUE strategy `alertaBaixoEstoqueAtivo` is on (AC-9). Also `listarNaoLidos`, `marcarLido`, `listarProdutosBaixoEstoque` (current `saldoDisponivel<=estoqueMinimo`, independent of alert history).
      Files: `service/EstrategiaService.java`, `MovimentacaoEstoqueService.java`, `AlertaEstoqueService.java`.
      Verify: `.\mvnw.cmd clean compile`; add/keep unit tests for the invariant and the alert crossing (pure JUnit with mocked repositories): `.\mvnw.cmd test`.

- [ ] 7. Create `UnidadeMedidaService` and `ProdutoService` in `service/`.
      `UnidadeMedidaService`: CRUD; duplicate sigla → `ConflictException` (409, AC-1); logical delete (ativo=false).
      `ProdutoService`: CRUD; duplicate codigo → 409; missing `unidadeMedidaId` → `EntityNotFoundException` (404, AC-2); when request `estoqueMinimo` is null apply `EstrategiaEstoque.estoqueMinimoPadrao` (NIT-2); logical delete; read assembles balances into `ProdutoResponse` (saldoDisponivel computed). Balance fields never settable via CRUD (AC-3).
      Files: `service/UnidadeMedidaService.java`, `ProdutoService.java`.
      Verify: `.\mvnw.cmd clean compile`; `.\mvnw.cmd test`.

- [ ] 8. Create `UnidadeMedidaResource`, `ProdutoResource`, `EstrategiaResource`, `AlertaResource` in `resource/` (thin JAX-RS under `/api`), with `@Tag`/`@Operation`.
      `/api/unidades` (CRUD, DELETE logical); `/api/produtos` (CRUD, filter by ativo); `/api/estrategias/{area}` GET+PUT for area∈{estoque,pedido,recebimento,expedicao}; `/api/alertas` GET(unread) + POST `/{id}/marcar-lido` + GET `/api/alertas/produtos-baixo-estoque`.
      Files: `resource/UnidadeMedidaResource.java`, `ProdutoResource.java`, `EstrategiaResource.java`, `AlertaResource.java`.
      Verify: `.\mvnw.cmd clean compile`; `@QuarkusTest`+RestAssured for AC-1, AC-2, AC-3, AC-10, AC-11, AC-14 where a DB/Dev Services is available: `.\mvnw.cmd test`.

- [ ] 9. Create `PedidoNumeroGenerator` + `RecebimentoService` in `service/`.
      `PedidoNumeroGenerator` (`@ApplicationScoped`): compute next numero from the PEDIDO strategy prefix (LJ/PV)/initial/increment and `maxNumeroForPrefix`, re-checking uniqueness inside the caller's transaction (AC-8). For this phase ALWAYS auto-number; treat `numeracaoAutomaticaAtiva=false` as unsupported — ignore the flag and keep auto-numbering, with a documenting comment (NIT-3).
      `RecebimentoService`: `criar` (persist RASCUNHO; if RECEBIMENTO strategy `autoConfirmar` on, delegate to the SAME `confirmar` logic in the same transaction — single ENTRADA code path, NIT-2 rev2); `confirmar` (pre-lock distinct produtoIds ascending via `lockProdutos`, ENTRADA per item, raise saldoFisico; RASCUNHO→CONFIRMADO; already CONFIRMADO/CANCELADO→409, AC-4); `cancelar` (if was CONFIRMADO: compensating SAIDA per item, origemTipo=RECEBIMENTO, origemId=recebimento.id; blocked 409 if it would make saldoFisico negative — §2.5/AC-13).
      Files: `service/PedidoNumeroGenerator.java`, `service/RecebimentoService.java`.
      Verify: `.\mvnw.cmd clean compile`; unit test numbering math; `.\mvnw.cmd test`.

- [ ] 10. Create `PedidoService` in `service/`.
      `criar`: read PEDIDO strategy, generate numero, snapshot `modoBaixa`; pre-lock distinct produtoIds ascending; RESERVA mode → RESERVA per item, status RESERVADO; BAIXA_DIRETA → SAIDA per item, status BAIXADO (AC-5/AC-6). `importarCsv(csvBody, tipo, cliente, plataforma)` (§2.7): JDK `BufferedReader(new StringReader(...))`, one `codigoProduto,quantidade` per line, tolerate+skip header; any bad line (unknown codigo, wrong columns, non-numeric/non-positive qty) or empty/zero-row body → reject whole import atomically, 422, collect all `ErroLinha`; on success create ONE Pedido through the normal `criar` path. FINDING NIT-1: `tipo` is required — validate in service and throw `BusinessException` (422 uniform body) when null/invalid rather than letting raw enum conversion yield 400/404; `cliente` optional; `plataforma` optional and ignored for FISICO. `listar` (filter tipo/período); `cancelar` (RESERVADO/BAIXADO→CANCELADO; EXPEDIDO or CANCELADO→409 per AC-15; compensating LIBERACAO_RESERVA for reserved or ENTRADA for direct baixa, origemTipo=PEDIDO, §2.5/AC-13); report via `countByTipoAndPeriodo` → `RelatorioPedidoResponse` (excludes CANCELADO, AC-12).
      Files: `service/PedidoService.java`.
      Verify: `.\mvnw.cmd clean compile`; unit test CSV parsing; `.\mvnw.cmd test`.

- [ ] 11. Create `ExpedicaoService` in `service/`.
      `criar`: link a Pedido, status PENDENTE; guard one-expedicao-per-pedido via `findByPedidoId` + the unique FK (second attempt → 409, NIT-1). `expedir`: pre-lock produtoIds ascending; RESERVA mode → LIBERACAO_RESERVA + SAIDA per item (lower saldoFisico and saldoReservado), Pedido→EXPEDIDO; BAIXA_DIRETA → no stock change, Pedido→EXPEDIDO (AC-5/AC-6); invalid source status → 409. `cancelar` (§2.5/AC-16): EXPEDIDO + RESERVA mode → ENTRADA (restore saldoFisico) + RESERVA (restore saldoReservado, re-apply A-1 guard; 409 if stock consumed meanwhile), origemTipo=EXPEDICAO, Expedicao→CANCELADO, Pedido→RESERVADO; EXPEDIDO + BAIXA_DIRETA → ENTRADA only, Pedido→BAIXADO; PENDENTE → no stock change, Pedido unchanged.
      Files: `service/ExpedicaoService.java`.
      Verify: `.\mvnw.cmd clean compile`; `.\mvnw.cmd test`.

- [ ] 12. Create `RecebimentoResource`, `PedidoResource`, `ExpedicaoResource` in `resource/` under `/api`, with `@Tag`/`@Operation`.
      `/api/recebimentos` GET/GET{id}/POST, POST `/{id}/confirmar`, POST `/{id}/cancelar`. `/api/pedidos` POST, GET list (filter tipo/período), GET `/{id}`, POST `/{id}/cancelar`, POST `/importar-csv` (`@Consumes("text/csv")`, `@QueryParam tipo/cliente/plataforma`, `String csvBody`), GET `/relatorio?inicio=&fim=`. `/api/expedicoes` POST, GET/GET{id}, POST `/{id}/expedir`, POST `/{id}/cancelar`.
      Files: `resource/RecebimentoResource.java`, `PedidoResource.java`, `ExpedicaoResource.java`.
      Verify: `.\mvnw.cmd clean compile`; `@QuarkusTest`+RestAssured flows for AC-4..AC-9, AC-12, AC-13, AC-15, AC-16 where DB/Dev Services available: `.\mvnw.cmd test`.

- [ ] 13. Full integration pass: run the whole build and test suite; fix any cross-layer seams; confirm OpenAPI generates.
      Files: none new (fixes only).
      Verify: `$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.11"; cd c:\mini-system-wms\backend; .\mvnw.cmd clean verify` — compile + unit tests pass; `@QuarkusTest` ACs pass against a reachable Postgres/Dev Services (note as environment limitation if neither is available). Clean up any temporary files.

## Findings resolution index (where each lives)
- MEDIUM-1 (lock→409): item 4 (`FallbackExceptionMapper` unwraps SQLState 40P01/55P03 → 409; comment re: lock_timeout) + item 6 (`lockProdutos` ascending-id ordering as primary defense).
- NIT-1 (CSV `tipo` required → 422 uniform): item 10 (service validation) + item 12 (resource wiring).
- NIT-2 (`estoqueMinimo` nullable Integer): item 5 (DTO) + item 7 (service applies strategy default when null).
- NIT-3 (always auto-number): item 9 (`PedidoNumeroGenerator` ignores `numeracaoAutomaticaAtiva=false`) + item 5 (no `numero` field on `CadastroPedidoRequest`).
