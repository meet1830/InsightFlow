# F009 — Bounded execution

M1 · Ask and verify · R3 · Done · 2026-12-22

Depends on accepted [F004 analytics source and fixtures](F004-analytics-source-and-fixtures.md) and [F008 SQL validation](F008-sql-validation.md). The developer approved this design on 2026-12-22. The extra row distinguishes overflow without rewriting SQL, and materialization releases the reader before rendering.

## Goal and scope

Give F010 a backend service that runs one validated read and returns a typed table or a safe failure. R3 fixes the limits at 30 seconds and 10,000 returned rows per query. A caller must be able to tell whether the table is complete before using it in a calculation.

Keep HTTP, browser rendering and question orchestration in F010. Exclude result persistence, business correctness checks, investigation budgets, user cancellation and SQL repair. Provide no raw SQL entry point.

## Approved design

1. Add an internal Spring service in `execution.api` accepting only F008's `SqlValidator.ValidatedQuery`. Recheck `Access.requireAnalyst()` before borrowing a connection. A user can lose access after validation. Propagate service denials immediately.
2. Use F004's qualified `analyticsPool` in a read-only transaction. Match F008's transaction-local `pg_catalog` search path and ordered typed bindings. Execute the exact validated SQL once with a prepared statement. Set PostgreSQL's transaction-local statement timeout to 30 seconds for execution. F008's three-second description timeout and the pool's five-second acquisition wait remain separate. This bounds database statement time, not total request latency.
3. Set JDBC `setMaxRows(10_001)`. Return at most 10,000 rows and set `truncated` only if the extra row exists. Discard that row. Preserve intentional SQL limits. A cap of 10,000 alone loses the distinction between an exact fit and overflow. Appending LIMIT would change the validated SQL and could conflict with an existing limit.
4. Return ordered column metadata (label, JDBC type and PostgreSQL type name) even for empty results. Store immutable rows by position so duplicate labels survive. Preserve nulls, exact decimals, booleans, integers, dates, timestamps and text. Fail explicitly on unsupported types. Materializing the table lets us release the connection before rendering. Streaming would hold a reader during consumption. The row cap does not bound bytes for wide values or work required for sorting.
5. Close the result set and statement, roll back and release the connection on every path. Discard partial rows on failure. Distinguish timeout, database denial, missing or changed objects detected at execution, source unavailable, unsupported result type and other execution errors. Never retry or fall back to application credentials. Keep SQL, bindings, rows and driver details out of logs and failure messages. Compatible schema changes may succeed with current metadata.

## Acceptance checks

Use disposable PostgreSQL and offline fixtures. Pass candidates through F008 before execution.

- Run `SELECT id FROM public.orders ORDER BY placed_at DESC, id DESC LIMIT ?` with INTEGER 5. Expect IDs 14, 13, 15, 12, 11 in order, matching F004, with no truncation.
- Check duplicate aliases, null cells, decimal precision and temporal types by ordinal. An empty filter retains column metadata and zero rows. A matching COUNT over the same empty input returns one row containing zero.
- Create an owner-seeded table with IDs 1 through 10,001. Order by ID and filter with bound upper values 9,999, 10,000 and 10,001. Expect 9,999, 10,000 and 10,000 rows respectively. Only the last result is truncated. An explicit LIMIT of 10,000 remains complete.
- Deny anonymous, admin-only and revoked callers before pool access. Revoke database SELECT after validation and expect a safe denial. Drop a referenced test column after validation and expect a schema failure. Execute F008's division-by-zero example and expect a runtime failure. No case returns partial rows or triggers another attempt.
- Hold an exclusive table lock from a separate owner transaction after validation. Verify the blocked read times out using a shortened test setting and separately verify the production 30-second setting. Release the lock and repeat the read successfully. Keep unsafe delay functions blocked by F008.
- With a single reader connection in tests, check release after success, truncation, timeout and failure. Confirm transaction settings do not leak and captured logs contain no sensitive fixture values.


**Interview question.** Why can a query returning five rows still time out, and why does a full 10,000-row table alone tell us nothing about truncation?

## Implementation walkthrough

[QueryExecutor](../../backend/insightflow-app/src/main/java/com/meetmehta/insightflow/execution/api/QueryExecutor.java) takes the immutable F008 handoff. Follow `execute` for authorization and the transaction, then `run` for binding, result metadata and the extra-row check. The PostgreSQL type name selects the Java type, including LocalDateTime for timestamp and OffsetDateTime for timestamptz. A column's position identifies its cells even when two labels match. Table.toString reports only dimensions and truncation.

F010 should handle `Failure` separately from an empty `Table`. A truncated table is a preview. Never compute a complete total from its rows. The implementation supports common scalar types. Binary, array, interval and other unmapped results return UNSUPPORTED_TYPE. SQLSTATE 57014 maps to TIMEOUT here. Revisit that classification when F017 introduces explicit cancellation.

## Manual checklist

Start Docker Desktop, use JDK 25 and run these commands from the repository root. No Gemini key or running application is required.

```sh
cd backend/insightflow-app
./mvnw -Dtest=QueryExecutorTest test
```

Inspect [QueryExecutorTest](../../backend/insightflow-app/src/test/java/com/meetmehta/insightflow/execution/api/QueryExecutorTest.java) in the debugger. The tests use F008 with a fixed discovery snapshot and a disposable PostgreSQL reader pool of size one.

- In `latestOrdersUseBoundLimitAndStableOrdering`, inspect the IDs and column metadata against the expected values above. Check `emptyProjectionRetainsMetadataAndCountReturnsZero` for zero rows versus one count.
- In `distinguishesExactFitFromOverflow`, compare the last two iterations. Both have 10,000 rows. Only the 10,001 input sets truncated. Confirm the explicit limit stays complete.
- In `rechecksAnalystBeforeBorrowing`, confirm denial through Spring and a simulated loss of analyst access before borrowing. IdentityTest separately checks admin-only denial. In `handlesDriftAndDenialWithoutRetry`, expect ACCESS_DENIED and SCHEMA_CHANGED.
- For the failure experiment, step through `lockTimeoutReleasesReaderForNextQuery`. The exclusive lock blocks a one-row read. Expect TIMEOUT at the shortened 150 ms setting, then success after rollback. Check `release` for zero borrowed connections and restored settings. The production 30,000 ms command is checked separately with a JDBC mock.

## Verification on 2026-12-22

The initial focused Maven run could not start Testcontainers because Docker was unavailable. After Docker Desktop started, `./mvnw -o -B -ntp -Dtest=QueryExecutorTest test` passed the first eight tests. Added a ninth test for production settings and connection loss.

From `backend/insightflow-app`, `./mvnw -o -B -ntp spotless:apply clean verify` passed all 157 tests including nine F009 tests, with zero failures, errors or skips. Architecture checks, packaging, Spotless and JaCoCo reporting passed. No live model or browser checks were run. The service has no HTTP or UI changes.

## Acceptance

The developer accepted F009 on 2026-12-22 and will push and merge the branch. F010 Question workspace is next for discussion.

Remaining technical debt includes memory use for wide rows. The row limit leaves individual cell size and total result bytes unbounded. Measure heap usage under concurrent reads before choosing additional limits.
