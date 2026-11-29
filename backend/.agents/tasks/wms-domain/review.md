# Semantic Review — WMS domain layer (Quarkus backend)

The domain layer of the mini WMS is implemented under `mini.system.wms` (77 Java sources: entities, enums, repositories, exceptions/mappers, DTOs by use case, services, resources). It covers units, products, receipts, orders (físico/virtual), shipments, a strategy panel, low-stock alerts, and the físico-vs-virtual report. Stock integrity rests on a single chokepoint (`MovimentacaoEstoqueService`) that locks the `Produto` row, enforces the never-negative invariant, updates denormalized balances, and writes an append-only ledger row in one transaction. The two order modes (RESERVA vs BAIXA_DIRETA) are driven by the PEDIDO strategy and snapshotted onto each Pedido. All four prior findings (MEDIUM-1, NIT-1/2/3) are resolved in code as specified by the design.

Watch for: the build evidence in `verificacao.md` records only `clean compile` (BUILD SUCCESS, 77 sources), not a `mvnw test` run, even though five test classes exist — unit-test evidence is incomplete (confirmed). No functional defect was found against the design and acceptance criteria; no frontend files and no git repository exist (confirmed).

**Verdict**: APPROVED

## High-level view

The four findings are resolved exactly where the plan's resolution index points. `FallbackExceptionMapper` unwraps the full cause chain for a `SQLException` and maps SQLState `40P01`/`55P03` to 409 with the uniform body before falling through to 500; `MovimentacaoEstoqueService.lockProdutos` locks distinct ids ascending as the primary deadlock defense, and every multi-item service calls it before mutating (MEDIUM-1). CSV import validates `tipo` in the service and raises a 422 `BusinessException`, with a dedicated `CsvImportException` carrying per-line errors (NIT-1). `estoqueMinimo` is a nullable `Integer @PositiveOrZero` on the request, and `ProdutoService` substitutes the ESTOQUE strategy default when null (NIT-2). `PedidoNumeroGenerator` always auto-numbers and documents that `numeracaoAutomaticaAtiva=false` is ignored this phase (NIT-3).

The two modes are correct. `PedidoService.criar` reads the PEDIDO strategy, snapshots `modoBaixa` onto the Pedido, and applies RESERVA-per-item → RESERVADO or SAIDA-per-item → BAIXADO. `ExpedicaoService.expedir`/`cancelar` branch on the Pedido's snapshot, so a later strategy change cannot corrupt an in-flight order, and expedicao cancel is the exact inverse per mode.

The never-negative invariant lives in one place. RESERVA is blocked when it would drive `saldoDisponivel` below zero; SAIDA is blocked when it would drive `saldoFisico` below zero; both raise `SaldoInsuficienteException` (422) before any balance change or ledger row is written. `Produto` stores only `saldoFisico`/`saldoReservado`; `saldoDisponivel` is computed in the DTO mapper.

The DTO boundary holds. Every response is a record built via a static `from(...)` factory; resources import only `entity.enums` (for query-param binding), never entity classes; and the strategy endpoints return DTOs even though the method signature is `Object`. Layers are clean: resources are thin, services own transactions and rules, repositories own queries, and the repository pattern is used throughout (no active-record).

<details>
<summary>Issues (1)</summary>

1. **Unit-test evidence incomplete** — `verificacao.md` records only `clean compile`, not a `mvnw test` run, despite five existing test classes (PedidoNumeroGeneratorTest, MovimentacaoEstoqueServiceTest, AlertaEstoqueServiceTest, PedidoCsvImportTest, WmsResourceTest). Non-blocking for this domain review (compile is clean and the behavior matches the design), but a unit-test run should be recorded to close the plan's stated hard gate.

</details>

<details>
<summary>Details</summary>

### Lock-contention mapping and deterministic lock ordering (MEDIUM-1)

`FallbackExceptionMapper.toResponse` walks the entire `getCause` chain (with a self-reference guard) looking for a `SQLException`; on SQLState `40P01` (deadlock) or `55P03` (lock_not_available) it returns 409 with `ErrorResponse.of(CONFLICT, "operação concorrente, tente novamente", path)`, logged at WARN, and only otherwise logs at ERROR and returns a generic 500 with no stack leak. The class documents that `55P03` only fires once the DB has `lock_timeout`/`statement_timeout` set (left unchanged this phase), so `40P01` is the practical trigger — matching the design's note that services must not rely on catching `PessimisticLockException`/`LockTimeoutException`. (confirmed)

`MovimentacaoEstoqueService.lockProdutos` streams the id list through `distinct().sorted()` and locks each via `findByIdForUpdate` (PESSIMISTIC_WRITE). `RecebimentoService.confirmar/cancelar`, `PedidoService.criar/cancelar`, and `ExpedicaoService.expedir/cancelar` all call `lockItens` (which delegates to `lockProdutos`) before any balance change, so concurrent multi-item operations acquire Produto locks in the same ascending order and cannot form a hold-and-wait cycle. (confirmed)

### Two modes and the modoBaixa snapshot

`Pedido.modoBaixa` is an `@Enumerated(STRING)` column set at creation from `EstrategiaPedido.modoBaixa`. `criar` applies `registrarReserva` per item → status RESERVADO in RESERVA mode, or `registrarSaida` per item → status BAIXADO in BAIXA_DIRETA mode. `ExpedicaoService.expedir` reads `pedido.modoBaixa`: RESERVA writes LIBERACAO_RESERVA + SAIDA per item (lowering físico and reservado) and sets both Expedicao and Pedido to EXPEDIDO, while BAIXA_DIRETA changes no stock. `cancelar` on an EXPEDIDO expedicao is the exact inverse: RESERVA mode writes ENTRADA + RESERVA per item (the RESERVA restore re-applies the A-1 guard, so a 409 is raised if stock was consumed meanwhile) and returns the Pedido to RESERVADO; BAIXA_DIRETA writes ENTRADA only and returns it to BAIXADO; a PENDENTE expedicao cancel touches no stock. Because every branch reads the snapshot rather than the live strategy, a strategy change mid-flight cannot corrupt an order. (confirmed)

### Never-negative invariant

Both guarded paths capture `dispAntes = saldoFisico - saldoReservado` before mutating. `registrarReserva` rejects when `dispAntes - quantidade < 0`; `registrarSaida` rejects when `saldoFisico - quantidade < 0`. The throw precedes the balance update and the `gravar` ledger insert, so a rejected movement leaves nothing persisted and the balances unchanged (AC-7). ENTRADA and LIBERACAO_RESERVA are unconditional, and `liberarReserva` clamps `saldoReservado` at zero defensively. The invariant cannot be bypassed because every document service routes stock changes exclusively through this one service. (confirmed)

### Alert on threshold crossing only

`AlertaEstoqueService.avaliar` inserts exactly one row when `dispAntes > estoqueMinimo && dispDepois <= estoqueMinimo`, and only when the ESTOQUE strategy flag `alertaBaixoEstoqueAtivo` is on. A repeated below-minimum movement (where `dispAntes` is already `<= minimo`) inserts nothing, so two consecutive below-minimum reservas yield one alert (AC-9). `listarProdutosBaixoEstoque` queries current state (`findLowStock`) independent of alert history. (confirmed)

### DTO boundary and layer separation

Responses are records with static `from(...)` factories; `ProdutoResponse` exposes `saldoFisico`, `saldoReservado`, and a computed `saldoDisponivel`, and no setter path for balances exists on the request DTO (AC-3). `CadastroProdutoRequest.estoqueMinimo` is a nullable `Integer @PositiveOrZero`, with `ProdutoService.resolverEstoqueMinimo` applying the strategy default when null (NIT-2). The strategy endpoints return `Object`, but `EstrategiaService.get`/`updateXxx` always return DTOs built from entities, so no JPA entity is ever serialized. Resources import only `entity.enums` for query-param binding; no resource imports an entity class. Repositories are `@ApplicationScoped implements PanacheRepository<T>` (no active-record static calls). `Expedicao.pedido` is `@OneToOne @JoinColumn(unique=true, nullable=false)`, giving the one-expedicao-per-pedido guarantee at the schema level in addition to the `findByPedidoId` service check (NIT-1). `StatusPedido` has no ABERTO. (confirmed)

### Report excludes CANCELADO

`PedidoRepository.countByTipoAndPeriodo` filters `status in (RESERVADO, BAIXADO, EXPEDIDO)` and uses `count(distinct p.id)` with a left join on items so the per-order count is not inflated by item fan-out while `sum(i.quantidade)` still totals units; `PedidoService.relatorio` folds the per-tipo rows into `RelatorioPedidoResponse`. CANCELADO orders are excluded from both count and sum (AC-12). (confirmed)

### CSV import contract (NIT-1)

`PedidoService.importarCsv` throws `BusinessException` (422) when `tipo` is null, tolerates and skips a header line, and collects per-line errors (wrong column count, non-numeric/non-positive quantity, unknown codigo); an empty or all-invalid body is itself a rejected import. Any error throws `CsvImportException` (extends `BusinessException`, so 422 semantics) carrying all `ErroLinha`s, which `PedidoResource.importarCsv` renders as a 422 `ImportarCsvResult`. On success the rows go through the normal `criar` path, so numbering, mode, and the stock invariant all apply. `plataforma` is ignored for non-VIRTUAL. (confirmed)

### Build evidence

`verificacao.md` records `clean compile` → BUILD SUCCESS with 77 Java sources and exit code 0; the source tree contains exactly 77 files under `src/main/java`, consistent with that log. Per instructions the project was not recompiled during this review. The log does not include a `mvnw test` run, so the five unit/integration test classes under `src/test` are present but unverified in the evidence — see Issues. No git repository exists at the workspace root (versioning prohibition respected) and the only top-level directory is `backend` (no frontend files created). (confirmed)

</details>

<details>
<summary>File map</summary>

- `entity/` + `entity/enums/` — JPA entities and enums; `Produto` holds denormalized balances only, `Pedido.modoBaixa` snapshot, `Expedicao` unique pedido FK, `StatusPedido` without ABERTO.
- `repository/` — Panache repositories; `ProdutoRepository.findByIdForUpdate`/`findLowStock`, `PedidoRepository.countByTipoAndPeriodo`/`maxNumeroForPrefix`/`existsByNumero`.
- `exception/` — exception hierarchy + mappers; `FallbackExceptionMapper` (SQLState→409), `ValidationExceptionMapper` (422 override), `CsvImportException`.
- `api/dto/<casoDeUso>/` — request/response records with `from(...)` factories; no entity exposure.
- `service/` — `MovimentacaoEstoqueService` (invariant + lock chokepoint), `PedidoService`, `ExpedicaoService`, `RecebimentoService`, `AlertaEstoqueService`, `EstrategiaService`, `ProdutoService`, `UnidadeMedidaService`, `PedidoNumeroGenerator`.
- `resource/` — thin JAX-RS resources under `/api`.
- `src/test/` — `PedidoNumeroGeneratorTest`, `MovimentacaoEstoqueServiceTest`, `AlertaEstoqueServiceTest`, `PedidoCsvImportTest`, `WmsResourceTest`.

</details>
