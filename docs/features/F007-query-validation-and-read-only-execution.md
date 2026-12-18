# F007 — Query validation and read-only execution

**Done · 2026-12-18** · The developer explicitly accepted F007 after the code walkthrough. The revised design and F006 changes were approved on 2026-12-17.

## Goal and boundaries

Execute a [F006 candidate](F006-structured-query-planning.md) through an in-process analytics Java service and return verifiable results to the future workspace. Reuse [F002 roles](F002-authentication-authorization.md), [F003 definitions and fixtures](F003-synthetic-analytics-dataset.md) and the [F004 catalog and restricted pool](F004-database-connectivity-schema-discovery.md).

Exclude arbitrary SQL, new analysis shapes, HTTP endpoints, streaming and UI (F008), retrieval, history, tenant management (F016) and remote execution (F031).

## Design decisions

### 1. Use two fixed Spring JDBC queries — approved

On 2026-12-17 the developer chose Spring JDBC. Both F006 query shapes fit the existing stack without adding a query builder.

Keep SQL and binding inside analytics. Use the existing pool with Spring JDBC prepared statements. Bind dates, allowed states and limits. Application code owns every identifier, join, formula and ordering. Only an internally validated plan can select a query.

| Allowed combination | Calculation and order |
| --- | --- |
| TREND / NET_REVENUE / ORDER_MONTH / MONTH_ASC | Aggregate captures and settled refunds separately per order before subtraction. Group by original order month in Asia/Kolkata, earliest first. |
| RANKING / UNIT_RETURN_RATE / CATEGORY / RATE_DESC_CATEGORY_ID_ASC | Aggregate settled quantities per item before joining completed purchases. Divide returned by purchased units per category. Sort by unrounded ratio descending then category ID ascending. |

Spring JDBC keeps both queries easy to compare with independent reference calculations. SQL errors surface in database tests. jOOQ with generated types would improve compile-time schema checks and composition as combinations grow, at the cost of a dependency and schema generation step. Both approaches need the same authorization checks.

### 2. Resolve authority at execution — shared scope approved

On 2026-12-17 the developer chose Option A. Use a shared, server-configured grant for both states to keep V0.1 provisioning simple. Resolve scope per request so narrower grants can be tested without managing individual assignments.

Require ANALYST on every call. Derive trusted context from current authentication, independently of planning. Initially grant analysts Maharashtra and Karnataka. Resolve ALL_AUTHORIZED to the actual granted set and always apply a shipping-state predicate. Deny absent or empty scope and explicit out-of-scope selections. Test narrower grants with a fixture. Per-user assignments would demonstrate regional differences live but require a new source of grants and provisioning.

Before acquiring a connection, reject missing fields, inconsistent combinations, invalid bounds and limits. Check the current published in-memory catalog version, required tables, columns and exact join edges for the chosen query. Require a matching ready snapshot. If unavailable, refreshing or changed, stop and request fresh planning. F004 planning can load metadata on demand. Execution must avoid triggering discovery for a rejected candidate. PostgreSQL grants remain independently enforced.

### 3. Bound work and expose outcomes

The developer prefers no fixed business caps on period length, monthly rows or ranking size and supports timeouts and connection pooling. Approved to preserve user intent while bounding resource use.

- Accept valid nonempty half-open periods, including partial months. Derive the trend row bound from the number of months touched. Accept any positive top N representable by QueryPlan, with checked parsing. Bind the derived or requested limit. Never allocate memory based on N or silently shorten the request.
- Revise F006 validation, clarification text and tests together. The [F006 amendment](F006-structured-query-planning.md#f007-amendment--2026-12-17) supersedes the top-ten and four-digit restrictions.
- Use the existing three-connection pool and a configurable three-second PostgreSQL statement timeout in the read-only transaction. Pool waits are separate. These controls alone do not bound application memory.
- Fetch and consume rows in bounded batches within the transaction. Avoid collecting the whole response in Java. Treat delivered batches as provisional until successful completion. A slow consumer occupies a connection, so propagate cancellation and test early release. Defer durable exports to F018.
- Return typed rows, units, effective filters and dates, metric definition, schema version and permitted parameterized SQL. Separate empty, denied, invalid, stale/unavailable schema, timeout, cancellation and execution failure. Discard partial rows. Provide cancellation for F008 to connect to the active statement. Never retry a denial or expose driver errors, credentials or row contents in logs.

## Observable acceptance criteria

1. Run deterministic F006 candidates through execution on migrated, seeded PostgreSQL with the restricted reader. Compare both shapes against F003 reference results, including June–November 2026 Maharashtra, split captures, partial refunds, ties, date boundaries and top N. Verify a fully refunded sale yields ₹0 and an empty period yields no rows.
2. Assert zero connection acquisitions for anonymous, viewer, admin-only, revoked or missing access, forbidden state, malformed plans, mismatched ordering, missing joins and stale or unavailable snapshots. A Maharashtra-only analyst requesting all authorized states gets only Maharashtra data.
3. Accept a 36-month trend, partial months and top 100 through planning and execution. Reject inconsistent trend limits, nonpositive N and overflow. Verify bound values, multiple batches without omissions and cancellation between batches.
4. Confirm writes fail under the reader. Force timeout, cancellation and outage in isolated integration tests. Verify safe outcomes, no partial success and a usable pool after recovery. Run backend verification and architecture checks without live model calls.

## Implementation and trade-offs

1. F006 parses digits with overflow checks in both normalization and format correction. Dates use the existing four-digit calendar format (years 0001–9999). A relative period must resolve within that calendar. Ranking size must fit a positive Java int.
2. Spring method security protects `QueryExecutor.execute`. Role failures raise Spring Security exceptions. `ExecutionPolicy` resolves the shared state grant, rejects incompatible fields and checks the complete F004 allowlist and references against the published snapshot. An invalid state grant yields DENIED. Refresh requires replanning if the snapshot changes before execution.
3. `AnalysisSql` owns two parameterized statements. The eligible order cohort and settled returns use the F003 midnight cutoff on 2026-12-01 in Asia/Kolkata. Revenue aggregates both sides separately to avoid multiplying split captures by partial refunds.
4. `ReadOnlyQueryExecutor` uses a dedicated read-only transaction on the existing reader pool. The statement timeout is transaction-local. The sink receives a cancellation action and immutable batches. Only an Answer confirms success. A zero-row Answer differs from a row containing ₹0. Consumers must discard provisional rows on failure.
5. [Configuration defaults](../../README.md#query-validation-and-execution) use 500 rows per fetch and batch. This is an implementation choice, unbenchmarked. A JDBC cursor limits buffered rows but occupies a connection during consumption. The statement timeout does not bound the overall request, consumer processing or pool wait. F008 owns browser cancellation and F015 owns the overall deadline.

## Verification on 2026-12-17

- From `backend/insightflow-app`, `./mvnw -ntp spotless:apply verify` passed 60 tests with none skipped, including ArchUnit and the execution policy tests. Spotless passed and JaCoCo generated its report. The initial sandboxed attempt could not lock the Maven cache. The authorized rerun succeeded.
- From the root, `./ops/scripts/test-discovery.sh` passed the fixture checks, five execution tests and three discovery tests with zero skipped. The disposable Compose project was removed.
- The outage test simulates a failed connection acquisition. The PostgreSQL suite uses real lock contention for timeout, cancellation between batches and a failing consumer. No live model calls, large-volume benchmarks or browser tests were run.

## Manual acceptance

With Java 25 and Docker running, use the repository root. No Gemini credentials or existing database are needed.

1. Run `./ops/scripts/test-discovery.sh` on port 55439 or set `TEST_ANALYTICS_PORT` to another available loopback port. Expect the isolated migrations, fixture checks and eight integration tests to pass. The script removes its disposable project.
2. To inspect actual rows, set a debugger breakpoint in `ReadOnlyQueryExecutor.deliver` at the full batch callback. Run `MAVEN_ARGS=-Dmaven.surefire.debug ./ops/scripts/test-discovery.sh` and attach the IDE remote debugger to localhost port 5005 when the test JVM waits, or inspect the assertions in `QueryExecutionIT`. Expect Maharashtra June through November 2026 to yield ₹600, ₹500, ₹300, ₹200, ₹300 and ₹240.50 in three batches of two. Karnataka June yields ₹0 and July yields no row.
3. Check top 100 against seven available categories. Beauty precedes Sports at 20% by ID. Verify the 36-month request succeeds without fabricating empty months.
4. For a failure experiment inspect `blockedReadTimesOutAndPoolRecovers`. It locks orders in the disposable database. Expect TIMEOUT with no batches after the configured 750 ms statement budget, then success after rollback. Inspect `cancellationAndConsumerFailureReleaseTheSingleConnection` for cancellation after one batch and reuse of the single connection.
5. From `backend/insightflow-app` run `./mvnw -ntp -Dtest=ExecutionPolicyTest test`. Check denied roles, narrowed scope, invalid ordering, missing joins and stale versions without a connection.

**Interview question.** Why can a query with LIMIT 5 still consume substantial database resources, and which risks do a statement timeout, pool size and cursor fetch size each address?

## Next action

After the developer pushes and merges F007, branch from updated `main` for F008. Connect browser cancellation to the execution callback and display batches as provisional until an Answer arrives. Leave overall deadlines to F015 and large-volume benchmarks to F022.
