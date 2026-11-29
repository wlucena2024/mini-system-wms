# Design Review — WMS Domain Layer (revision 3)

Reviewed artifact: `c:\mini-system-wms\backend\.agents\tasks\wms-domain\design.md`
Reviewed fresh, without the authoring context. Claims about the stack and the existing project were verified against the actual files in `c:\mini-system-wms\backend`.

This is the third revision of the design; PART 4 and PART 5 record that the earlier reviews' 2 HIGH + 7 MEDIUM + 2 MEDIUM findings were resolved. This pass re-checks those resolutions landed and looks for anything still open.

---

## Verified Assumptions

These design claims were checked against source and found correct:

- **Base package / module layout.** Design targets `mini.system.wms` under `c:\mini-system-wms\backend`. `pom.xml` has `<groupId>mini.system.wms</groupId>` and `maven.compiler.release=21`. No Java sources exist yet (`src/main/java` absent), so this is a clean pre-implementation design — nothing to contradict. Confirmed.
- **Stack + "no new dependencies".** §2.14 lists quarkus-rest, quarkus-rest-jackson, hibernate-orm-panache, jdbc-postgresql, arc, hibernate-orm, hibernate-validator, smallrye-openapi, plus test scope quarkus-junit + rest-assured. Every one is present in `pom.xml` and nothing else is. The design introduces no dependency the pom lacks. Confirmed.
- **Quarkus version.** Design says Quarkus 3.33.4.1; `pom.xml` `quarkus.platform.version` = `3.33.4.1`. Confirmed.
- **`quarkus-rest` is the RESTEasy Reactive stack.** The `io.quarkus:quarkus-rest` artifact is indeed the reactive stack; the design's reasoning that `FileUpload`/multipart would need extra setup and that a `text/csv` String body is stack-native is accurate. Confirmed.
- **Hibernate `generation=update`.** §2.15 / Out-of-Scope says schema is built via Hibernate `generation=update`. `application.properties` has `quarkus.hibernate-orm.database.generation=${WMS_DB_GENERATION:update}`. Confirmed.
- **Datasource / password.** The user asked to use password `mara3595`. `application.properties` sets `quarkus.datasource.password=${WMS_DB_PASSWORD:mara3595}` against `wms_db` / `wms_user`. Consistent with the original request. Confirmed.
- **Bean Validation 422 override is technically possible.** A user `@Provider ExceptionMapper<ConstraintViolationException>` does take precedence over the RESTEasy Reactive built-in mapper, so returning 422 instead of the default 400 is achievable as described in §2.9/NFR-4. Confirmed as feasible.
- **Frontend out of scope for this step.** Workspace root contains only `backend/`; the design correctly scopes the frontend to a separate workflow. Consistent.
- **Cancellation math (AC-5/AC-6 vs AC-16/§2.5).** Re-derived: RESERVA expedir leaves fisico 5→2, reservado 0; `Expedicao.cancelar` writes ENTRADA (+3 → fisico 5) + RESERVA (+3 → reservado 3, disponivel 2) — matches AC-16. BAIXA_DIRETA leaves fisico 2; cancel writes ENTRADA only (+3 → 5) — matches AC-16. Internally consistent.

## Unverified / Wrong Assumptions

- No design claim was found to be factually wrong against the codebase.
- One assumption cannot be verified short of implementation and a running Postgres: that a DB **lock-acquisition timeout surfaces as a catchable `PessimisticLockException`/`LockTimeoutException`** (or a persistence exception carrying the deadlock SQLState) that the service can translate to 409 (§2.3, §2.9). The exact exception type Hibernate throws for a Postgres lock timeout/deadlock is environment- and config-dependent (it may arrive wrapped as a `PersistenceException`/`LockAcquisitionException`). This is called out as MEDIUM-1 below — not because the intent is wrong, but because the design names specific exception types without a verified catch strategy.

---

## Findings

### MEDIUM-1 — Lock-timeout → 409 mapping names exception types that may not be what is thrown
Location: §2.3 (deterministic lock ordering paragraph), §2.9 (`ConflictException` bullet), §2.11 (DB lock-acquisition edge case).

The design commits to catching `PessimisticLockException`/`LockTimeoutException` and rethrowing `ConflictException` (409). With Hibernate ORM on Postgres, a lock wait/deadlock does not reliably arrive as those JPA types — it is commonly wrapped (e.g. `org.hibernate.exception.LockAcquisitionException` or a generic `jakarta.persistence.PersistenceException` / `PessimisticLockException` only sometimes), and a Postgres deadlock surfaces with SQLState `40P01` while a lock timeout needs `lock_timeout`/`statement_timeout` to even fire (otherwise the statement blocks indefinitely rather than throwing). As written, the catch block could miss the real exception and fall through to the 500 fallback, contradicting §2.11's guarantee.

Concrete fix: either (a) downgrade this to a best-effort backstop and have the fallback mapper inspect the SQLState chain — map `40P01` (deadlock) and `55P03` (lock_not_available) to 409 in `FallbackExceptionMapper` by unwrapping causes, rather than catching specific JPA types in each service; and state that without `quarkus.datasource.jdbc.additional-jdbc-properties` / a DB `lock_timeout` configured, a contended lock *blocks* instead of throwing. Or (b) drop the 409-on-timeout promise from §2.11's guarantees and keep the deterministic ordering (which already prevents deadlock cycles) as the primary mechanism, documenting lock-timeout-to-409 as "if a timeout is configured." Pick one and make §2.3/§2.9/§2.11 agree.

### NIT-1 — CSV endpoint: `tipo` query param nullability / validation unspecified
Location: §2.7 endpoint signature, FR-6, §2.10 `POST /importar-csv`.

`importar(@QueryParam("tipo") TipoPedido tipo, @QueryParam("cliente") String cliente, @QueryParam("plataforma") String plataforma, String csvBody)`. The design does not state what happens when `tipo` is missing or not one of FISICO/VIRTUAL (JAX-RS enum conversion of a bad value yields 404/400 from the framework, not the uniform 422 body), nor whether `cliente` is required, nor whether `plataforma` is required when `tipo=VIRTUAL`. The body-level rules (empty body → 422) are specified; the param-level rules are not.

Concrete fix: specify in §2.7 — "`tipo` is required; a missing or unparseable `tipo` is normalized to a 422 uniform-body error (validate in the resource/service, not via raw enum conversion); `cliente` optional; `plataforma` optional and ignored for FISICO." Add one line to AC coverage if desired.

### NIT-2 — `estoqueMinimo` validation vs. "default from strategy at create time" can conflict
Location: §2.8 validation examples (`estoqueMinimo @PositiveOrZero`), §2.1 Produto (`estoqueMinimo … default from strategy at create time`), §2.6 `EstrategiaEstoque.estoqueMinimoPadrao` (default 1).

`CadastroProdutoRequest.estoqueMinimo` is validated `@PositiveOrZero`, but Produto also says the value defaults from the ESTOQUE strategy when not supplied. If the field is a primitive `int` in the request record it can never be null, so "default from strategy" is unreachable (0 always wins). The design does not say whether `estoqueMinimo` on the request is optional (nullable `Integer`) so the strategy default can apply.

Concrete fix: make `CadastroProdutoRequest.estoqueMinimo` an `Integer` (nullable) with `@PositiveOrZero`; service applies `EstrategiaEstoque.estoqueMinimoPadrao` when null. State this in §2.8.

### NIT-3 — Numbering generator: interaction of `numeracaoAutomaticaAtiva=false` with required unique `numero`
Location: §2.3 `PedidoNumeroGenerator`, §2.6 `EstrategiaPedido.numeracaoAutomaticaAtiva`, §2.1 Pedido (`numero` unique, FR-6).

`numero` is unique and required, and auto-numbering can be turned off (`numeracaoAutomaticaAtiva`, default true). The design never says where `numero` comes from when auto-numbering is off — must the client supply it in `CadastroPedidoRequest`? Is it then validated for uniqueness/prefix? `CadastroPedidoRequest` fields are not enumerated, so this path is undefined.

Concrete fix: either (a) state that this phase always auto-numbers and `numeracaoAutomaticaAtiva=false` is deferred/rejected, or (b) add an optional `numero` to `CadastroPedidoRequest`, required-and-unique-checked only when the flag is off. Document the choice in §2.3/§2.8.

---

## Verdict

HIGH: 0
MEDIUM: 1 (MEDIUM-1)
NIT: 3

One MEDIUM finding (lock-timeout → 409 mapping relies on unverified exception types / unconfigured DB timeout). Count of HIGH+MEDIUM is greater than zero.

**Verdict: CHANGES_REQUESTED**
