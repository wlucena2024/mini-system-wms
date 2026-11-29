# WMS Domain Layer — Requirements & Technical Design

Artifact: domain layer of the Quarkus WMS backend.
Target module: `c:\mini-system-wms\backend`, base package `mini.system.wms`.
Stack (LOCKED once approved): Java 21, Quarkus 3.33.4.1, Hibernate ORM with Panache (repository pattern), PostgreSQL 17, Jakarta Bean Validation (Hibernate Validator), SmallRye OpenAPI, JAX-RS (quarkus-rest) with Jackson. No new dependencies are introduced (see Dependency note).

---

## PART 1 — REQUIREMENTS

### 1.1 Summary

Build the domain/backend layer of a mini WMS that lets companies and individual resellers control stock without manual balance adjustments. The system must register units of measure, products, inbound receipts (recebimentos), orders (pedidos — physical "LJ" or virtual "PV"), and shipments (expedições); it must keep stock balances automatically through movement records, support two order-to-shipment modes (reserve vs. direct write-off) governed by a general strategies panel, generate order numbers per a configurable strategy, raise low-stock alerts, and produce physical-vs-virtual order balance reports. The deliverable of this step is the domain layer: entities, repositories, services, resources, DTOs, exceptions.

### 1.2 Functional Requirements

FR-1 UnidadeMedida: full CRUD. Fields `sigla` (unique, e.g. UN/KG/CX/L), `descricao`, `ativo`. DELETE is logical (set `ativo=false`).

FR-2 Produto: full CRUD. Fields `codigo`/SKU (unique), `nome`, `descricao`, reference to `UnidadeMedida`, `estoqueMinimo` (parametrizable), `ativo`. Stock balance is NOT editable through CRUD; it is derived and maintained by movements. The product response DTO exposes the current available balance, physical balance, and reserved balance as calculated fields. DELETE is logical.

FR-3 MovimentacaoEstoque: an append-only ledger. Fields `produto`, `tipo` (ENTRADA, SAIDA, RESERVA, LIBERACAO_RESERVA), `quantidade`, `dataHora`, origin document reference (`origemTipo` + `origemId`/`origemNumero`), `observacao`. Available balance = Σ ENTRADA − Σ SAIDA − Σ (active RESERVA). The system maintains denormalized `saldoFisico` and `saldoReservado` on Produto, updated inside each movement transaction, and always writes the MovimentacaoEstoque row for history/traceability.

FR-4 Negative-balance guard: any SAIDA or RESERVA that would make the relevant balance negative must be rejected with a business exception; no movement row and no balance change are persisted.

FR-5 Recebimento: entity with items (`produto` + `quantidade`), `fornecedor` (text), `data`, `status` (RASCUNHO, CONFIRMADO, CANCELADO). Actions `confirmar` (generates ENTRADA movements and raises physical balance) and `cancelar`. RECEBIMENTO strategy may auto-confirm on create.

FR-6 Pedido: `tipo` (FISICO/LOJA → prefix "LJ"; VIRTUAL/PLATAFORMA → prefix "PV"), generated `numero`, optional `plataforma` + `numeroExterno` (for external/virtual orders), `cliente` (text), `data`, `status`, items (`produto` + `quantidade`). Number generation is controlled by the active PEDIDO strategy (per-type prefix, custom initial value, increment interval) and must be unique. Input can be manual typing or CSV import (CSV posted as a `text/csv` request body — see §2.7); an API-based intake is deferred to a later phase.

FR-7 Order-to-shipment, two modes (selected by the active strategy):
- RESERVA mode: creating the pedido creates RESERVA movements (raises `saldoReservado`, lowers available, physical unchanged). Shipment confirms the physical write-off (LIBERACAO_RESERVA + SAIDA, lowers physical and reserved).
- BAIXA_DIRETA mode: creating the pedido creates SAIDA movements directly (lowers physical); shipment only marks as shipped with no stock change.

FR-8 Expedicao: linked to a Pedido; `data`, `status` (PENDENTE, EXPEDIDO, CANCELADO), `transportadora`, `observacao`. Action `expedir` applies the rule for the mode under which the pedido was created; action `cancelar`.

FR-9 Strategies panel: persisted, parametrizable strategies grouped by area (PEDIDO, RECEBIMENTO, EXPEDICAO, ESTOQUE). Each area is readable (GET) and updatable (PUT). Minimum fields per area are listed in §2.6.

FR-10 Low-stock alert: when a RESERVA or SAIDA drives a product's available balance to or below its `estoqueMinimo` (or the default from the ESTOQUE strategy), register an AlertaEstoque row (`produto`, `saldoNoMomento`, `estoqueMinimo`, `dataHora`, `lido`). Endpoints: list products currently in low-stock; list alerts; mark an alert as read.

FR-11 Reports: physical-vs-virtual pedido balance (count and total quantity) over a period. The report counts only effective pedidos — status in {RESERVADO, BAIXADO, EXPEDIDO}; CANCELADO pedidos are excluded (a cancelled order is not a sale and must not inflate the físico/virtual balance).

FR-12 REST surface: CRUDs for UnidadeMedida, Produto; Recebimento with confirmar/cancelar; Pedido create/list/cancel; Expedicao create/expedir/cancel; strategy GET/PUT per area; the report/alert endpoints above. All under `/api`. OpenAPI `@Tag`/`@Operation` where valuable.

FR-13 All responses map entities to DTOs; JPA entities are never serialized directly. Request DTOs carry Bean Validation constraints.

### 1.3 Non-Functional Requirements

NFR-1 Consistency: every balance mutation (receipt confirm, order create, shipment) runs in a single `@Transactional` service method; the ledger row and the denormalized balances commit together or not at all.

NFR-2 Concurrency: balance updates use a pessimistic row lock on the Produto so two concurrent movements cannot both read a stale balance (see §2.4). When a single transaction must lock more than one Produto (multi-item Pedido/Recebimento), the locks are acquired in a fixed order (distinct `produtoId`s de-duplicated and sorted ascending) so concurrent multi-item operations can never deadlock (see §2.3). When one transaction must lock more than one Produto (multi-item Pedido/Recebimento), locks are acquired in a deterministic order (distinct `produtoId`s de-duplicated and sorted ascending) so concurrent multi-item operations cannot deadlock (see §2.3).

NFR-3 Traceability: the MovimentacaoEstoque ledger is append-only; balances are always reconstructable from it.

NFR-4 Consistent error contract: all business/validation failures return a uniform JSON body `{ status, error, message, timestamp, path, violations? }` via a single ExceptionMapper layer. Bean-validation failures return **422** (a deliberate deviation from the RESTEasy Reactive default of 400) with a `violations` array; the custom `ValidationExceptionMapper` overrides the framework's built-in `ConstraintViolationException` mapper (see §2.9).

NFR-5 Testability: business rules live in services with no JAX-RS coupling, so they are unit-testable; resources are covered by RestAssured integration tests (dependencies already present).

### 1.4 Acceptance Criteria (testable, numbered)

AC-1 Creating a UnidadeMedida with a `sigla` that already exists returns HTTP 409 with the uniform error body; a valid one returns 201 with the created resource DTO.

AC-2 Posting a Produto with a non-existent `unidadeMedidaId` returns **404** (`EntityNotFoundException`, see §2.8) with the uniform error body; a valid one returns 201 and the response DTO reports `saldoFisico=0`, `saldoReservado=0`, `saldoDisponivel=0`.

AC-3 A Produto response DTO never contains raw entity fields for balances other than the three calculated ones; attempting to PUT balance fields is ignored (not part of the update DTO).

AC-4 Confirming a Recebimento with two items (qty 10 and 5) creates exactly two ENTRADA movements and raises the products' `saldoFisico` by 10 and 5; confirming an already CONFIRMADO or CANCELADO receipt returns 409.

AC-5 With RESERVA mode active, creating a Pedido for 3 units of a product with `saldoFisico=5, saldoReservado=0` yields `saldoReservado=3`, `saldoDisponivel=2`, `saldoFisico=5`, and one RESERVA movement; expedir then yields `saldoFisico=2, saldoReservado=0` with LIBERACAO_RESERVA + SAIDA movements.

AC-6 With BAIXA_DIRETA mode active, creating the same Pedido yields `saldoFisico=2, saldoReservado=0` and one SAIDA movement; expedir changes no balance and only sets status EXPEDIDO.

AC-7 Creating a Pedido/RESERVA/SAIDA for a quantity exceeding available balance returns 422 with a business-exception body; no movement row is persisted and balances are unchanged.

AC-8 With auto-numbering enabled, PEDIDO prefix "LJ", initial 1000, increment 1, the first two physical orders get `numero` "LJ1000" and "LJ1001"; virtual orders use the "PV" sequence independently. Two numbers are never duplicated.

AC-9 A single RESERVA/SAIDA movement that *crosses* the threshold (previous `saldoDisponivel > estoqueMinimo`, new `saldoDisponivel <= estoqueMinimo`) creates exactly one AlertaEstoque row with `lido=false`, and the low-stock list endpoint then includes that product. A *subsequent* qualifying movement while the product is already at/below minimum (previous already `<= estoqueMinimo`) creates NO new row. Thus two consecutive below-minimum reservas yield exactly one alert row (see MEDIUM-1 resolution, §2.3).

AC-10 The alerts list endpoint returns unread alerts; marking an alert read flips `lido=true` and it no longer appears in the unread filter.

AC-11 GET `/api/estrategias/pedido` returns the current PEDIDO strategy; PUT updates it and a subsequent order create honors the new mode/prefix/increment.

AC-12 The report endpoint for a date range returns counts and summed quantities split into FISICO and VIRTUAL, counting only pedidos whose status is in {RESERVADO, BAIXADO, EXPEDIDO}; a CANCELADO pedido in the range is excluded from both the count and the summed quantity.

AC-13 Cancelling a Recebimento/Pedido/Expedicao after it has moved stock reverses the balance via compensating movements (see §2.5) rather than editing balances silently. The compensating ledger row carries the `origemTipo` pinned in §2.5 (RECEBIMENTO for a receipt cancel, PEDIDO for a pedido/expedicao cancel), never AJUSTE.

AC-14 Posting a request DTO that fails Bean Validation (e.g. `CadastroUnidadeRequest` with blank `sigla`) returns HTTP **422** (not the framework default 400) with the uniform body plus a `violations` array of `{ field, message }` entries, produced by the custom `ValidationExceptionMapper` (see §2.9, NFR-4).

AC-15 With RESERVA mode active and a created Pedido in status `RESERVADO`, calling `cancelar` moves it to `CANCELADO`; calling `cancelar` (on the Pedido) for an `EXPEDIDO` pedido returns 409 (see the Pedido state table in §2.1).

AC-16 With RESERVA mode, a Pedido for 3 units of a product that reached `saldoFisico=2, saldoReservado=0` after expedir (as in AC-5): calling `Expedicao.cancelar` on the EXPEDIDO expedicao writes one ENTRADA and one RESERVA per item, returning the product to `saldoFisico=5, saldoReservado=3, saldoDisponivel=2`, sets the Expedicao to CANCELADO and the Pedido back to RESERVADO. With BAIXA_DIRETA mode (as in AC-6, product at `saldoFisico=2`): `Expedicao.cancelar` writes one ENTRADA per item, returning `saldoFisico=5`, Expedicao CANCELADO, Pedido BAIXADO. Cancelling a PENDENTE expedicao changes no balance and leaves the Pedido status unchanged.

### 1.5 Out of Scope (this step)

- Frontend (React/TS) — separate workflow.
- API-based external order intake (phase 2); only manual + CSV intake modeled now.
- Authentication/authorization/multi-tenancy.
- Database migrations tooling (Hibernate `generation=update` is used as configured).
- Multi-warehouse / location/bin management, lot/expiry tracking, pricing/invoicing.

### 1.6 Assumptions requiring interpretation (resolved here)

A-1 "Saldo físico negativo" guard — interpreted as: ENTRADA always allowed; RESERVA blocked if it would push `saldoDisponivel < 0`; SAIDA blocked if it would push `saldoFisico < 0`. BAIXA_DIRETA SAIDA is checked against `saldoFisico`.

A-2 CSV import for pedidos — committed to a single mechanism: the resource reads the raw CSV as a `text/csv` request body (`String csvBody`), avoiding multipart entirely. Rationale: `quarkus-rest` is the RESTEasy Reactive stack, where file upload would require the `@RestForm("file") FileUpload` API plus body-size config; a plain `text/csv` body is simpler, stack-native, and needs no extra configuration. Multipart is explicitly NOT used this phase. Parsing uses the JDK only (no new dependency); see §2.7.

A-3 "Active RESERVA" — a RESERVA movement is active until a matching LIBERACAO_RESERVA is written (on expedir or on pedido cancel). We track reserved totals via the denormalized `saldoReservado` rather than scanning the ledger each time.

A-4 Expedicao mode coherence — the mode is captured on the Pedido at creation time (`modoBaixa` snapshot) so later strategy changes do not corrupt in-flight orders. EXPEDICAO strategy is kept consistent with PEDIDO (see §2.6).

A-5 Quantities are integers (whole units). Decimal units (KG, L) are acknowledged but deferred; the field type choice (§2.1) leaves room without committing to fractional logic now.

---

## PART 2 — TECHNICAL DESIGN

### 2.0 Overview

The domain is a classic layered Quarkus application. Resources (JAX-RS) are thin: they validate request DTOs, call a service, and map the result to a response DTO. Services own all business rules and transactions. Repositories (PanacheRepository) own persistence queries. Entities are plain JPA classes managed by Panache's repository pattern (no active-record static methods, keeping services explicit and testable). A single source of truth for stock lives in the MovimentacaoEstoque ledger, with denormalized `saldoFisico`/`saldoReservado` on Produto for fast reads and for enforcing the negative-balance invariant under a row lock. A small set of enums encodes movement types, document statuses, and strategy modes. One ExceptionMapper family turns business exceptions into the uniform JSON error contract.

### 2.1 Entities (`mini.system.wms.entity`)

All entities use a Long `id` (`@GeneratedValue IDENTITY`). Monetary/pricing fields are out of scope. Quantities are `int` for now (A-5). Timestamps are `LocalDateTime` (`dataHora`) / `LocalDate` (`data`).

- `UnidadeMedida` — `id`, `sigla` (unique, `@Column(unique=true)`), `descricao`, `ativo` (default true).

- `Produto` — `id`, `codigo` (unique SKU), `nome`, `descricao`, `@ManyToOne UnidadeMedida unidadeMedida`, `estoqueMinimo` (int, default from strategy at create time), `saldoFisico` (int, default 0), `saldoReservado` (int, default 0), `ativo`. `saldoDisponivel` is NOT stored; it is computed as `saldoFisico - saldoReservado` in the DTO mapper. The entity holds no transient balance logic.

- `MovimentacaoEstoque` — `id`, `@ManyToOne Produto produto`, `@Enumerated(STRING) TipoMovimentacao tipo`, `quantidade` (int), `dataHora`, `@Enumerated(STRING) OrigemDocumento origemTipo` (RECEBIMENTO, PEDIDO, EXPEDICAO, AJUSTE), `origemId` (Long, nullable), `origemNumero` (String, nullable — e.g. pedido numero), `observacao`. Append-only (no update/delete in services).

- `Recebimento` — `id`, `fornecedor`, `data`, `@Enumerated(STRING) StatusRecebimento status`, `@OneToMany(cascade=ALL, orphanRemoval=true) List<RecebimentoItem> itens`.
- `RecebimentoItem` — `id`, `@ManyToOne Recebimento recebimento`, `@ManyToOne Produto produto`, `quantidade`.

- `Pedido` — `id`, `numero` (unique), `@Enumerated(STRING) TipoPedido tipo` (FISICO, VIRTUAL), `plataforma` (nullable), `numeroExterno` (nullable), `cliente`, `data`, `@Enumerated(STRING) StatusPedido status` (RESERVADO, BAIXADO, EXPEDIDO, CANCELADO), `@Enumerated(STRING) ModoBaixa modoBaixa` (snapshot of strategy at creation, A-4), `@OneToMany(cascade=ALL, orphanRemoval=true) List<PedidoItem> itens`. The status state machine is fixed (there is no ABERTO; a Pedido never exists without having applied its stock effect at creation):

  | Action | From | To | On invalid source status |
  |---|---|---|---|
  | `criar` (RESERVA mode) | (new) | RESERVADO | — |
  | `criar` (BAIXA_DIRETA mode) | (new) | BAIXADO | — |
  | `expedir` | RESERVADO, BAIXADO | EXPEDIDO | 409 (e.g. already EXPEDIDO/CANCELADO) |
  | `cancelar` (on Pedido) | RESERVADO, BAIXADO | CANCELADO | 409 if EXPEDIDO or already CANCELADO |
  | `Expedicao.cancelar` (RESERVA mode, Expedicao EXPEDIDO) | EXPEDIDO | RESERVADO | — |
  | `Expedicao.cancelar` (BAIXA_DIRETA mode, Expedicao EXPEDIDO) | EXPEDIDO | BAIXADO | — |

  Expedir acts on the `Expedicao` but transitions the linked `Pedido` to EXPEDIDO; the two stay consistent. The EXPEDIDO→RESERVADO/BAIXADO reversal is reachable ONLY via `Expedicao.cancelar` (§2.5), never via `Pedido.cancelar` — so a direct `Pedido.cancelar` on an EXPEDIDO pedido still returns 409 (AC-15 unchanged). Cancelling a PENDENTE Expedicao changes no stock and leaves the Pedido status untouched.
- `PedidoItem` — `id`, `@ManyToOne Pedido pedido`, `@ManyToOne Produto produto`, `quantidade`.

- `Expedicao` — `id`, `@OneToOne @JoinColumn(name="pedido_id", unique=true) Pedido pedido` (the `unique=true` FK enforces at most one Expedicao per Pedido at the schema level, NIT-1), `data`, `@Enumerated(STRING) StatusExpedicao status` (PENDENTE, EXPEDIDO, CANCELADO), `transportadora`, `observacao`.

- `AlertaEstoque` — `id`, `@ManyToOne Produto produto`, `saldoNoMomento` (int), `estoqueMinimo` (int), `dataHora`, `lido` (default false).

- Strategy entities (see §2.6 for the modeling decision): `EstrategiaPedido`, `EstrategiaRecebimento`, `EstrategiaExpedicao`, `EstrategiaEstoque` — one singleton row each.

- Enums (in a nested `entity.enums` package): `TipoMovimentacao` (ENTRADA, SAIDA, RESERVA, LIBERACAO_RESERVA), `OrigemDocumento` (RECEBIMENTO, PEDIDO, EXPEDICAO, AJUSTE — AJUSTE reserved for manual adjustments, out of scope this phase), `StatusRecebimento` (RASCUNHO, CONFIRMADO, CANCELADO), `TipoPedido` (FISICO, VIRTUAL), `StatusPedido` (RESERVADO, BAIXADO, EXPEDIDO, CANCELADO), `ModoBaixa` (RESERVA, BAIXA_DIRETA), `StatusExpedicao` (PENDENTE, EXPEDIDO, CANCELADO), `AreaEstrategia` (ESTOQUE, PEDIDO, RECEBIMENTO, EXPEDICAO).

### 2.2 Repositories (`mini.system.wms.repository`)

`PanacheRepository<T>` implementations (injected, repository pattern): `UnidadeMedidaRepository` (`findBySigla`), `ProdutoRepository` (`findByCodigo`, `findByIdForUpdate` using `LockModeType.PESSIMISTIC_WRITE`, `findLowStock`), `MovimentacaoEstoqueRepository`, `RecebimentoRepository`, `PedidoRepository` (`existsByNumero`, `maxNumeroForPrefix`, `countByTipoAndPeriodo` returning counts+sums grouped by `tipo`, filtering `status IN (RESERVADO, BAIXADO, EXPEDIDO)` so CANCELADO is excluded per FR-11/NIT-3), `ExpedicaoRepository`, `AlertaEstoqueRepository` (`findUnread`), and one repository per strategy entity (or a generic strategy repo — see §2.6).

### 2.3 Services (`mini.system.wms.service`)

Each public mutating method is `@Transactional`. Services depend on repositories and on each other where needed (e.g. PedidoService → MovimentacaoService, EstrategiaService).

- `UnidadeMedidaService`, `ProdutoService` — CRUD; logical delete via `ativo`. Produto read assembles balances for the DTO.
- `MovimentacaoEstoqueService` — the single chokepoint for balance changes. Methods: `registrarEntrada`, `registrarReserva`, `registrarSaida`, `liberarReserva`, each (a) locks the Produto row (`PESSIMISTIC_WRITE` via `findByIdForUpdate`), (b) validates the invariant (FR-4/A-1), (c) updates denormalized balances, (d) persists the ledger row, (e) for RESERVA/SAIDA, delegates low-stock evaluation to `AlertaEstoqueService.avaliar(produto, saldoDisponivelAnterior, saldoDisponivelNovo)`, passing the available balance captured before and after the decrement so the mapper can detect a threshold crossing. This centralization guarantees the invariant can never be bypassed and that alerts fire exactly on the crossing movement.

  Deterministic lock ordering (deadlock avoidance, MEDIUM-1): the per-item methods above lock exactly one Produto. Multi-item operations (PedidoService.criar/cancelar, RecebimentoService.confirmar/cancelar, ExpedicaoService.expedir/cancelar) must NOT call the per-item methods in arbitrary item order. Instead each multi-item service first collects the distinct `produtoId`s of all items, de-duplicates and sorts them ascending, then pre-locks them in that fixed order via a single `MovimentacaoEstoqueService.lockProdutos(List<Long> produtoIdsOrdenados)` helper (calls `ProdutoRepository.findByIdForUpdate` in ascending id order) before applying any balance change. Because every transaction acquires Produto locks in the same ascending-id sequence, two concurrent multi-item operations touching the same products can never hold-and-wait in opposite order, so they cannot deadlock. Per-item methods invoked afterward re-use the already-held locks (same transaction). A DB lock-acquisition timeout, should one still occur, is mapped by a dedicated branch of the exception layer to 409 `ConflictException` ("operação concorrente, tente novamente") rather than falling through to 500 (§2.9).
- `RecebimentoService` — `criar` (persists RASCUNHO; if the RECEBIMENTO strategy `autoConfirmar` is on, it immediately **delegates to the same `confirmar` logic within the same create transaction** rather than taking a separate shortcut, so there is a single ENTRADA code path and traceability/NFR-3 holds identically whether confirmation is manual or automatic), `confirmar` (→ ENTRADA per item, multi-item pre-lock in ascending-id order per §2.3; RASCUNHO → CONFIRMADO; already CONFIRMADO/CANCELADO → 409), `cancelar` (compensating SAIDA if it was confirmed, §2.5).
- `PedidoService` — `criar` (reads PEDIDO strategy: generates numero via `PedidoNumeroGenerator`, snapshots `modoBaixa` — the resulting status is RESERVADO in RESERVA mode or BAIXADO in BAIXA_DIRETA mode per the state table in §2.1; then RESERVA per item in RESERVA mode or SAIDA per item in BAIXA_DIRETA mode), `importarCsv(String csvBody, TipoPedido tipo, String cliente, String plataforma)` (A-2/§2.7), `listar`, `cancelar` (allowed only from RESERVADO/BAIXADO → CANCELADO; EXPEDIDO/CANCELADO → 409; compensating LIBERACAO_RESERVA for reserved, or ENTRADA for direct baixa, §2.5), and the report query.
- `ExpedicaoService` — `criar` (links a Pedido, status PENDENTE; guards one-expedicao-per-pedido, NIT-1: a `findByPedidoId` check plus a unique FK constraint, second attempt → 409), `expedir` (RESERVA mode: LIBERACAO_RESERVA + SAIDA per item, lower physical, Pedido → EXPEDIDO; BAIXA_DIRETA: no stock change, just status, Pedido → EXPEDIDO), `cancelar` (EXPEDIDO → the exact inverse per mode defined in §2.5, Pedido → RESERVADO/BAIXADO; PENDENTE → no stock change, Pedido unchanged). Multi-item expedir/cancel pre-lock Produto rows in ascending-id order (§2.3 lock ordering).
- `AlertaEstoqueService` — `avaliar(produto, saldoDisponivelAnterior, saldoDisponivelNovo)` after each RESERVA/SAIDA. Trigger rule (chosen to avoid alert spam while honoring the user's "ao atingir a quantidade mínima ou abaixo" intent): insert an AlertaEstoque **only on the movement that crosses the threshold** — `saldoDisponivelAnterior > estoqueMinimo` AND `saldoDisponivelNovo <= estoqueMinimo` — provided the ESTOQUE strategy `alertaBaixoEstoqueAtivo` flag is on. A subsequent movement that leaves the balance still `<= estoqueMinimo` (anterior already `<= estoqueMinimo`) does NOT insert a new row, so a product generates one alert per threshold-crossing event rather than one per movement. If an ENTRADA later raises the balance back above `estoqueMinimo`, the next crossing can alert again. Other methods: `listarNaoLidos`, `marcarLido`, `listarProdutosBaixoEstoque` (queries current `saldoDisponivel <= estoqueMinimo`, independent of alert history).
- `EstrategiaService` — `get(area)` / `update(area, dto)` for the four areas; guarantees each singleton exists (lazy-initialize defaults on first read).
- `PedidoNumeroGenerator` — a `@ApplicationScoped` helper used inside PedidoService's transaction; computes next numero from the strategy's prefix/initial/increment and the current max for that prefix, re-checking uniqueness.

### 2.4 Concurrency & the denormalized-balance decision (justified)

Decision: keep denormalized `saldoFisico`/`saldoReservado` on Produto AND always write a MovimentacaoEstoque row. Justification: (1) reads (product lists, low-stock checks, order validation) are frequent and must be O(1), not a ledger aggregation per call; (2) the negative-balance invariant (FR-4) needs a single authoritative number to check-and-decrement atomically; (3) the ledger preserves full history and lets us reconstruct/repair balances if they ever drift. The risk of denormalization (drift under concurrency) is mitigated by doing every mutation through `MovimentacaoEstoqueService` under a `PESSIMISTIC_WRITE` lock on the Produto row, inside one transaction with the ledger insert. Alternative considered: compute balances purely from the ledger on demand (no denormalized fields). Rejected because the hot-path validation and listing cost grows with ledger size and still needs locking to be race-free.

### 2.5 Cancellation / compensation semantics (AC-13)

Cancellations never edit balances silently; they write compensating ledger rows so history stays truthful. The `origemTipo` of each compensating row is pinned to the document being cancelled (never AJUSTE — AJUSTE is reserved for manual adjustments, out of scope):
- Recebimento CONFIRMADO → cancel: SAIDA per item, `origemTipo=RECEBIMENTO`, `origemId=recebimento.id`. Blocked if it would make `saldoFisico` negative (stock already shipped) → 409 with explanation.
- Pedido RESERVADO (not yet expedido) → cancel: LIBERACAO_RESERVA per item, `origemTipo=PEDIDO`, `origemId=pedido.id`, `origemNumero=pedido.numero` (lowers `saldoReservado`).
- Pedido BAIXADO (not yet expedido) → cancel: ENTRADA per item, `origemTipo=PEDIDO`, `origemId=pedido.id`, `origemNumero=pedido.numero` (restores `saldoFisico`).
- Expedicao EXPEDIDO → cancel: the exact inverse of expedir, `origemTipo=EXPEDICAO`, `origemId=expedicao.id`, per the Pedido's snapshot `modoBaixa`:
  - RESERVA mode: write **ENTRADA** per item (restore `saldoFisico`, undoing the SAIDA from expedir) **and RESERVA** per item (restore `saldoReservado`, undoing the LIBERACAO_RESERVA from expedir). Net effect: balances return to the post-pedido-creation state (`saldoFisico` restored, `saldoReservado` restored). Expedicao → CANCELADO, Pedido → **RESERVADO**.
  - BAIXA_DIRETA mode: write **ENTRADA** per item (restore `saldoFisico`; nothing was reserved). Expedicao → CANCELADO, Pedido → **BAIXADO**.
  The ENTRADA restore is unconditional (adding stock never violates the invariant); the RESERVA restore re-applies the available-balance guard (A-1) exactly as the original pedido creation did, and if it would now fail (stock consumed by other movements since expedir) the cancel is rejected with 409 `ConflictException` and nothing is persisted. After cancel the Pedido is back in RESERVADO/BAIXADO and may be cancelled or re-expedited normally. Expedicao PENDENTE → cancel: no stock change, Expedicao → CANCELADO, Pedido unchanged.

### 2.6 Strategies panel modeling (justified)

Decision: dedicated entity per area (`EstrategiaPedido`, `EstrategiaRecebimento`, `EstrategiaExpedicao`, `EstrategiaEstoque`), each a single configuration row. Justification: the fields are heterogeneous and strongly typed (int increment, enum ModoBaixa, boolean flags, string prefixes). A generic `chave/valor` table (the alternative) would force string parsing, lose compile-time validation and Bean Validation, and make the GET/PUT DTOs awkward. Dedicated entities give clean typed DTOs, straightforward validation, and clear OpenAPI schemas — worth the four small tables. Each entity is a lazily-initialized singleton (fixed id = 1, defaults applied on first read).

Fields:
- `EstrategiaEstoque`: `estoqueMinimoPadrao` (int, default 1), `alertaBaixoEstoqueAtivo` (bool, default true).
- `EstrategiaPedido`: `modoBaixa` (ModoBaixa, default RESERVA), `prefixoFisico` (default "LJ"), `prefixoVirtual` (default "PV"), `numeroInicialFisico`, `numeroInicialVirtual` (default 1000), `incremento` (default 1), `numeracaoAutomaticaAtiva` (bool, default true).
- `EstrategiaRecebimento`: `autoConfirmar` (bool, default false).
- `EstrategiaExpedicao`: no configurable stock-mode field this phase. Expedir **always** follows the Pedido's snapshot `modoBaixa` (A-4), so pedido and expedicao are coherent by construction — no flag is needed or exposed. The entity still exists as a singleton placeholder so the four-area GET/PUT surface is uniform; for this phase its only field is `observacoes` (free text, optional), reserved for future expedition-specific parameters. Removing the inert `modoCoerenteComPedido` flag avoids a settable-but-no-effect trap (see MEDIUM-2 resolution).

### 2.7 CSV pedido import (A-2)

`PedidoService.importarCsv(csvBody, tipo, cliente, plataforma)` parses a simple CSV (one `codigoProduto,quantidade` per line; a header line `codigoProduto,quantidade` is tolerated and skipped) with `new BufferedReader(new StringReader(csvBody))` from the JDK (no new dependency). Each row resolves the Produto by codigo; an unknown codigo, a malformed line (wrong column count, non-numeric quantity) or a non-positive quantity collects a line-level error with the 1-based line number. Behavior on failure: if ANY line errors, the whole import is rejected atomically (transaction rollback) and the response (`ImportarCsvResult`) lists all offending lines — chosen over partial import so stock never ends half-applied; an empty body or zero valid rows is itself a rejected import (422). On success the parsed rows become a single Pedido created through the normal `criar` path (strategy, numbering, mode all honored).

Concrete endpoint (committed shape, stack-native for `quarkus-rest`):
```java
@POST
@Path("/importar-csv")
@Consumes("text/csv")
@Produces(MediaType.APPLICATION_JSON)
public ImportarCsvResult importar(
    @QueryParam("tipo") TipoPedido tipo,
    @QueryParam("cliente") String cliente,
    @QueryParam("plataforma") String plataforma,
    String csvBody) { ... }
```
No multipart, no `FileUpload`, no body-size tuning required.

### 2.8 DTOs (`mini.system.wms.api.dto` + per-use-case subpackages)

Java records, request/response separated, validation on requests. Exact user-cited packages honored:
- `api.dto.cadastroUnidade`: `CadastroUnidadeRequest`, `UnidadeResponse`.
- `api.dto.cadastroProduto`: `CadastroProdutoRequest`, `ProdutoResponse` (with `saldoFisico`, `saldoReservado`, `saldoDisponivel`).
- `api.dto.recebimento`: `CadastroRecebimentoRequest` (+ item record), `RecebimentoResponse`.
- `api.dto.pedido`: `CadastroPedidoRequest` (+ item record), `PedidoResponse`, `ImportarCsvResult` (`record ImportarCsvResult(boolean sucesso, Long pedidoId, String numero, int linhasProcessadas, List<ErroLinha> erros)` with `record ErroLinha(int linha, String mensagem)`), `RelatorioPedidoResponse` (`record RelatorioPedidoResponse(long qtdFisico, long totalUnidadesFisico, long qtdVirtual, long totalUnidadesVirtual, LocalDate inicio, LocalDate fim)`).
- `api.dto.expedicao`: `CadastroExpedicaoRequest`, `ExpedicaoResponse`.
- `api.dto.estrategia`: `EstrategiaEstoqueDto`, `EstrategiaPedidoDto`, `EstrategiaRecebimentoDto`, `EstrategiaExpedicaoDto` (used for both GET and PUT). `EstrategiaExpedicaoDto` carries only `observacoes` this phase (no stock-mode flag — see §2.6 / MEDIUM-2).
- `api.dto.alerta`: `AlertaResponse`, `ProdutoBaixoEstoqueResponse`.
Mapping entity↔DTO is done by static `from(...)` factory methods on the response records (or small `@ApplicationScoped` mapper classes if a method grows). Chosen: static factories for simplicity; no MapStruct (no new dependency).

Validation examples: `sigla` `@NotBlank @Size(max=10)`; `codigo` `@NotBlank`; `estoqueMinimo` `@PositiveOrZero`; item `quantidade` `@Positive`; `unidadeMedidaId`/`produtoId` `@NotNull`. Referential existence (e.g. unidadeMedidaId points to a real row) is checked in the service, not Bean Validation → a missing reference returns 404 (`EntityNotFoundException`) rather than 422; constraint violations on the payload return 422. This split is the documented resolution for AC-2.

### 2.9 Exceptions (`mini.system.wms.exception`)

- `BusinessException` (base, carries an HTTP-ish status hint) → mapped to 422.
- `SaldoInsuficienteException extends BusinessException` (FR-4).
- `ConflictException` (duplicate sigla/codigo/numero, invalid status transition, second Expedicao for a Pedido, and — defensively — a DB lock-acquisition timeout/deadlock surfaced during a multi-item locked operation per §2.3) → 409. Lock-timeout mapping: the multi-item services catch the JPA `PessimisticLockException`/`LockTimeoutException` (and the driver's deadlock SQLState via the persistence exception) and rethrow as `ConflictException` so the client sees 409 "operação concorrente, tente novamente" instead of the 500 fallback.
- `EntityNotFoundException` → 404.
- `ValidationExceptionMapper implements ExceptionMapper<jakarta.validation.ConstraintViolationException>` (annotated `@Provider`). This deliberately **overrides** the RESTEasy Reactive built-in `ConstraintViolationException` mapper (which by default returns 400 with its own shape). Ours returns **422** with the uniform body plus a `violations` array `[{ field, message }]`, where `field` is the leaf property path of each violation. The deviation from the framework default (400 → 422) is intentional and documented so the error contract is uniform across business and validation failures.
- `BusinessExceptionMapper`, `ConflictExceptionMapper`, `NotFoundExceptionMapper` (or one generic `@Provider` mapper switching on type) producing the uniform body `{ status, error, message, timestamp, path }`. Chosen: a small set of `@Provider ExceptionMapper`s sharing a single `ErrorResponse` record builder. Logging: business/validation failures logged at WARN (expected conditions); unexpected exceptions caught by a fallback mapper logged at ERROR and returned as 500 with a generic message (no stack trace leaked).

### 2.10 Resources (`mini.system.wms.resource`), all under `/api`

- `UnidadeMedidaResource` — `/api/unidades` GET list, GET `/{id}`, POST, PUT `/{id}`, DELETE `/{id}` (logical).
- `ProdutoResource` — `/api/produtos` GET list (filterable by `ativo`), GET `/{id}`, POST, PUT `/{id}`, DELETE `/{id}`.
- `RecebimentoResource` — `/api/recebimentos` GET/GET{id}/POST, POST `/{id}/confirmar`, POST `/{id}/cancelar`.
- `PedidoResource` — `/api/pedidos` POST (respects strategy), GET list (filter tipo/período), GET `/{id}`, POST `/{id}/cancelar`, POST `/importar-csv`, GET `/relatorio?inicio=&fim=`.
- `ExpedicaoResource` — `/api/expedicoes` POST, GET/GET{id}, POST `/{id}/expedir`, POST `/{id}/cancelar`.
- `EstrategiaResource` — `/api/estrategias/{area}` GET and PUT for area ∈ {estoque, pedido, recebimento, expedicao}.
- `AlertaResource` — `/api/alertas` GET (unread filter), POST `/{id}/marcar-lido`, and GET `/api/alertas/produtos-baixo-estoque` (current low-stock product list). Placed on `AlertaResource` to keep all alerting endpoints together.

OpenAPI: `@Tag` per resource, `@Operation(summary=...)` on non-obvious actions (confirmar, expedir, importar-csv, relatorio).

### 2.11 Edge cases

- Duplicate `sigla`/`codigo`/`numero` → ConflictException (409).
- Invalid status transitions (confirm an already-confirmed receipt, expedir a cancelled pedido, cancel an expedido pedido directly) → ConflictException (409).
- Creating a second Expedicao for a Pedido that already has one → ConflictException (409), guarded by the `findByPedidoId` service check and the `unique=true` FK (NIT-1).
- Expedicao cancel whose RESERVA restore would exceed available balance (stock consumed meanwhile) → ConflictException (409), nothing persisted (§2.5).
- DB lock-acquisition timeout during a multi-item lock → ConflictException (409), not 500 (§2.3, §2.9).
- Reserva/saida beyond available/physical balance → SaldoInsuficienteException (422), nothing persisted.
- Pedido with empty items or item quantity ≤ 0 → 422 (Bean Validation + service check).
- Product referenced by movements cannot be hard-deleted → logical delete only.
- CSV with any bad line → whole import rejected, all errors reported (§2.7).
- Low-stock alert flag off → no AlertaEstoque rows written even at/below minimum.
- Concurrent orders on the same product → serialized by the pessimistic lock; the second sees the updated balance (NFR-2).
- Numero generation race → uniqueness re-checked inside the locked transaction; retry/compute-max guards against gaps-vs-duplicates (duplicates rejected, gaps tolerated).

### 2.12 Testability

Unit-testable (plain JUnit, no container): `PedidoNumeroGenerator` (prefix/initial/increment math), balance-invariant logic in `MovimentacaoEstoqueService` (with mocked repositories), CSV parsing, DTO mappers. Integration-testable (`@QuarkusTest` + RestAssured, deps already present): full flows per AC (receipt confirm → balance, order create per mode → balances/movements, expedir, low-stock alert creation, strategy GET/PUT affecting behavior, report endpoint). The strict service/resource separation keeps rules unit-testable without HTTP.

### 2.13 Package / class map

```
mini.system.wms
├─ entity
│   ├─ UnidadeMedida, Produto, MovimentacaoEstoque
│   ├─ Recebimento, RecebimentoItem
│   ├─ Pedido, PedidoItem, Expedicao, AlertaEstoque
│   ├─ EstrategiaEstoque, EstrategiaPedido, EstrategiaRecebimento, EstrategiaExpedicao
│   └─ enums: TipoMovimentacao, OrigemDocumento, StatusRecebimento,
│             TipoPedido, StatusPedido, ModoBaixa, StatusExpedicao, AreaEstrategia
├─ repository
│   ├─ UnidadeMedidaRepository, ProdutoRepository, MovimentacaoEstoqueRepository
│   ├─ RecebimentoRepository, PedidoRepository, ExpedicaoRepository, AlertaEstoqueRepository
│   └─ EstrategiaEstoqueRepository, EstrategiaPedidoRepository,
│       EstrategiaRecebimentoRepository, EstrategiaExpedicaoRepository
├─ service
│   ├─ UnidadeMedidaService, ProdutoService, MovimentacaoEstoqueService
│   ├─ RecebimentoService, PedidoService, PedidoNumeroGenerator
│   ├─ ExpedicaoService, AlertaEstoqueService, EstrategiaService
├─ resource
│   ├─ UnidadeMedidaResource, ProdutoResource, RecebimentoResource
│   ├─ PedidoResource, ExpedicaoResource, EstrategiaResource, AlertaResource
├─ exception
│   ├─ BusinessException, SaldoInsuficienteException, ConflictException, EntityNotFoundException
│   ├─ ErrorResponse (record)
│   └─ mappers: BusinessExceptionMapper, ConflictExceptionMapper,
│               NotFoundExceptionMapper, ValidationExceptionMapper, FallbackExceptionMapper
└─ api.dto
    ├─ cadastroUnidade: CadastroUnidadeRequest, UnidadeResponse
    ├─ cadastroProduto: CadastroProdutoRequest, ProdutoResponse
    ├─ recebimento: CadastroRecebimentoRequest (+Item), RecebimentoResponse
    ├─ pedido: CadastroPedidoRequest (+Item), PedidoResponse, ImportarCsvResult, RelatorioPedidoResponse
    ├─ expedicao: CadastroExpedicaoRequest, ExpedicaoResponse
    ├─ estrategia: EstrategiaEstoqueDto, EstrategiaPedidoDto, EstrategiaRecebimentoDto, EstrategiaExpedicaoDto
    └─ alerta: AlertaResponse, ProdutoBaixoEstoqueResponse
```

### 2.14 Dependency note

No new dependencies. All needs are covered by the existing pom: REST (quarkus-rest + jackson), Panache + Hibernate ORM, JDBC PostgreSQL, Hibernate Validator, SmallRye OpenAPI, Arc. CSV handled with the JDK; mapping via static factories (no MapStruct). If a later phase adds API-based order intake or migrations (Flyway), that would be proposed then — not here.

### 2.15 Build / run reminder (for the implementation step)

Set JDK 21 before any Maven command (default `java` is Java 8):
```
$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.11"
cd c:\mini-system-wms\backend
.\mvnw.cmd clean compile
.\mvnw.cmd test
```
PowerShell separator is `;`, never `&&`. Datasource/`application.properties` stay unchanged; Hibernate `generation=update` builds the schema from these entities.

---

## PART 3 — Interpretation summary

- A-1 Negative-balance rule split (available for RESERVA, physical for SAIDA) — chosen for correctness of the two-mode flow.
- A-2 CSV import is atomic (all-or-nothing) with JDK parsing — chosen so stock is never half-applied and no dependency is added.
- A-3/A-4 Reserved tracked via denormalized `saldoReservado`; `modoBaixa` snapshotted on the Pedido — chosen so strategy changes don't corrupt in-flight orders.
- A-5 Integer quantities now; decimal units deferred.
- Strategy panel = dedicated typed singleton entities (not generic key/value) — chosen for type safety and clean DTOs/OpenAPI (§2.6).
- Denormalized balances + append-only ledger under pessimistic lock — chosen for O(1) reads and a race-free invariant with full history (§2.4).
- Reference-existence errors → 404, payload constraint errors → 422 (§2.8) — chosen for a predictable error contract.

---

## PART 4 — Responses to design review (revision 1)

Review: `design-review.md` / `design-review.json`, verdict CHANGES_REQUESTED (2 HIGH, 5 MEDIUM, 4 NIT). Every finding is addressed below; each resolution stays within the original requirements.

- **HIGH-1 (CSV intake mechanism)** — ADDRESSED. Committed to a single mechanism: `@Consumes("text/csv")` reading the raw body as a `String`, parsed with `BufferedReader(new StringReader(...))`. Multipart/`FileUpload` is explicitly removed. Updated A-2, §2.7 (now includes the concrete endpoint signature), and FR-6. This is stack-native for `quarkus-rest` and needs no body-size config.

- **HIGH-2 (AC-2 contradicts §2.8)** — ADDRESSED. AC-2 now asserts a single value: **404** (`EntityNotFoundException`) for a missing `unidadeMedidaId`. §2.8 and §2.11 already resolve missing references to 404, so all three sections agree.

- **MEDIUM-1 (low-stock trigger/dedup)** — ADDRESSED. §2.3 `AlertaEstoqueService.avaliar` now takes before/after available balances and inserts a row **only on the threshold-crossing movement** (`anterior > minimo` and `novo <= minimo`); subsequent below-minimum movements insert nothing. `MovimentacaoEstoqueService` passes both values. AC-9 rewritten to assert exactly one row per crossing and none for a repeated below-minimum movement. The `<=` comparison (matching the user's "ao atingir a quantidade mínima ou abaixo") is preserved.

- **MEDIUM-2 (inert `modoCoerenteComPedido` flag)** — ADDRESSED by option (a): the flag is removed from the entity and the DTO. §2.6 now states expedir always follows the Pedido's snapshot `modoBaixa`, so coherence holds by construction; `EstrategiaExpedicao`/`EstrategiaExpedicaoDto` carry only an optional `observacoes` placeholder so the four-area GET/PUT surface stays uniform.

- **MEDIUM-3 (Pedido status machine)** — ADDRESSED. §2.1 now carries an explicit state table (criar→RESERVADO/BAIXADO, expedir→EXPEDIDO, cancelar→CANCELADO, EXPEDIDO cancel→409). `ABERTO` is removed from `StatusPedido` everywhere (entity, enum list). §2.3 `PedidoService` and new AC-15 reflect the transitions.

- **MEDIUM-4 (validation mapper override)** — ADDRESSED. §2.9 now states `ValidationExceptionMapper implements ExceptionMapper<ConstraintViolationException>`, explicitly overriding the RESTEasy Reactive built-in and returning 422 (documented deviation from the default 400) with a `violations` array. NFR-4 updated and new AC-14 asserts the status and body shape.

- **MEDIUM-5 (compensation `origemTipo`)** — ADDRESSED. §2.5 now pins the origem per case: Recebimento cancel → SAIDA `origemTipo=RECEBIMENTO`; Pedido cancel → LIBERACAO_RESERVA/ENTRADA `origemTipo=PEDIDO`; Expedicao cancel → `origemTipo=EXPEDICAO`. AJUSTE is reserved for manual adjustments (out of scope). The `OrigemDocumento` enum values are enumerated in §2.1, and AC-13 asserts the pinned origem.

- **NIT-1 (`saldoDisponivel` wording)** — ADDRESSED. §2.1 trimmed to a single statement: computed as `saldoFisico - saldoReservado` in the DTO mapper; the entity holds no transient logic.

- **NIT-2 (PowerShell separator)** — NO CHANGE (informational; the `;`-not-`&&` reminder in §2.15 is correct and kept).

- **NIT-3 (report response shape)** — ADDRESSED. §2.8 now defines `RelatorioPedidoResponse(long qtdFisico, long totalUnidadesFisico, long qtdVirtual, long totalUnidadesVirtual, LocalDate inicio, LocalDate fim)` and the `ImportarCsvResult` shape alongside it.

- **NIT-4 (low-stock route placement)** — ADDRESSED. §2.10 states only the chosen route `GET /api/alertas/produtos-baixo-estoque`; the ProdutoResource aside is removed.

---

## PART 5 — Responses to design review (revision 2)

Review: `design-review.md` / `design-review.json`, verdict CHANGES_REQUESTED (2 MEDIUM, 3 NIT); the seven revision-1 findings were confirmed resolved. Each revision-2 finding is addressed below, and every choice stays within the original requirements (the two stock modes, the never-negative invariant, and the pedido/expedicao coherence the user asked for).

- **MEDIUM-1 (multi-row pessimistic lock ordering / deadlock risk)** — ADDRESSED. NFR-2 and §2.3 now pin a deterministic lock order: any transaction that must touch more than one Produto (multi-item `PedidoService.criar/cancelar`, `RecebimentoService.confirmar/cancelar`, `ExpedicaoService.expedir/cancelar`) first collects the distinct `produtoId`s, de-duplicates and sorts them ascending, and pre-locks them in that fixed order through a single `MovimentacaoEstoqueService.lockProdutos(List<Long>)` helper before any balance change. Because every transaction acquires Produto locks in the same ascending-id sequence, concurrent multi-item operations cannot form a hold-and-wait cycle, so they cannot deadlock. As a defensive backstop, a DB lock-acquisition timeout maps to 409 `ConflictException` (not the 500 fallback) — reflected in §2.3 and §2.9. §2.11's "serialized by the pessimistic lock" line is now consistent with this ordering rule.

- **MEDIUM-2 (expedicao cancel leaves Pedido status undefined)** — ADDRESSED. The §2.1 Pedido state table now carries the explicit reverse transitions `EXPEDIDO → RESERVADO` (RESERVA mode) and `EXPEDIDO → BAIXADO` (BAIXA_DIRETA mode), reachable **only** through `Expedicao.cancelar` (never through `Pedido.cancelar`, so AC-15's 409 is untouched). §2.5 replaces the vague "re-create the reservation as applicable" with the concrete movement list per mode: RESERVA mode writes ENTRADA (restore `saldoFisico`) + RESERVA (restore `saldoReservado`) and the RESERVA restore re-applies the A-1 available-balance guard (409 if stock was consumed meanwhile); BAIXA_DIRETA mode writes ENTRADA only; a PENDENTE expedicao cancel changes no stock. `ExpedicaoService.cancelar` in §2.3 points at this, and new **AC-16** asserts the resulting balances and statuses in reverse of AC-5/AC-6, making AC-13 verifiable for the expedicao case.

- **NIT-1 (expedicao-per-pedido uniqueness)** — ADDRESSED. §2.1 now declares `@OneToOne @JoinColumn(name="pedido_id", unique=true)` on `Expedicao.pedido` (schema-level guarantee) AND §2.3 `ExpedicaoService.criar` adds a `findByPedidoId` guard returning 409 `ConflictException` on a second attempt; §2.11 edge cases note it.

- **NIT-2 (auto-confirm reuses confirmar path)** — ADDRESSED. §2.3 `RecebimentoService.criar` now states that when `autoConfirmar` is on it delegates to the same `confirmar` logic within the same create transaction, so there is a single ENTRADA code path and NFR-3 traceability holds identically for manual and automatic confirmation.

- **NIT-3 (report CANCELADO inclusion)** — ADDRESSED. FR-11, AC-12, and §2.2 `countByTipoAndPeriodo` now state the filter explicitly: the report counts pedidos with status in {RESERVADO, BAIXADO, EXPEDIDO} and excludes CANCELADO.
