# F008 — SQL validation

M1 · Ask and verify · R3 · Done · 2026-12-21

Depends on accepted [F007 SQL generation](F007-sql-generation.md). Reuse [F005 discovery](F005-schema-discovery.md) and [F004 reader isolation](F004-analytics-source-and-fixtures.md). The developer explicitly approved implementation on 2026-12-21.

## Goal

Decide whether a generated candidate can proceed to F009. F007's offline fixture deliberately returns a well-formed candidate containing `DELETE FROM public.orders`. F008 must reject it before any candidate SQL reaches JDBC. Even a successful validation performs only metadata reads.

## Discussion on 2026-12-21

The developer approved [JSqlParser](https://github.com/JSQLParser/JSqlParser) and prefers broad read support. The initial one-table proposal reduced implementation work by avoiding alias and nested scope resolution. There is no safety reason to exclude joins as a class. The developer approved broad analytical reads and a safe function allowlist to support open-ended questions while excluding unsafe operations. F004’s `databaseGrantsDenyChangesEvenWithoutJdbcReadOnly` checks that PostgreSQL rejects direct mutations independently of application validation.

## Revised approval

The developer approved replacing the custom renderer and local column, alias and type inference with restricted PostgreSQL Parse/Describe. Retain deterministic safety checks before submitting SQL and test the previously rejected analytical examples. The goal is wider coverage with less duplicated database logic.

## Implementation walkthrough

1. [SqlValidator](../../backend/insightflow-app/src/main/java/com/meetmehta/insightflow/validation/api/SqlValidator.java) takes a `SqlGenerator.Candidate`. It rechecks analyst access before parsing or discovery. A clarification or model failure stays outside validation. JSqlParser 5.4 must parse a single SELECT. Unsupported input never falls back to raw SQL.
2. [QueryCheck](../../backend/insightflow-app/src/main/java/com/meetmehta/insightflow/validation/api/QueryCheck.java) walks the statement, including each CTE, set branch, derived table, join condition, nested expression, aggregate filter and window frame. Base tables must be qualified and visible in the latest F005 snapshot. Unqualified sources must refer to previously checked CTEs. Check function names against the allowlist, restrict casts and operators, reject writes and locking clauses, and require explicit projections. Check JDBC positions against the ordered F007 parameters. LIMIT requires a positive integer binding and OFFSET a nonnegative one.
3. [SqlText](../../backend/insightflow-app/src/main/java/com/meetmehta/insightflow/validation/api/SqlText.java) bounds input and checks that JSqlParser's SQL representation preserves the original tokens, including quoted identifiers and literals. Only whitespace and unquoted case may vary after removing an optional trailing semicolon. Implementation limits are 16,384 characters, 1,024 tokens, 24 levels of parentheses and a 1,500 ms parser timeout setting.
4. [PostgresDescription](../../backend/insightflow-app/src/main/java/com/meetmehta/insightflow/validation/api/PostgresDescription.java) opens a separate read-only transaction on the restricted analytics pool. Two fixed SET LOCAL commands pin search_path to pg_catalog and set a three-second statement timeout. Configure the fresh PreparedStatement with the typed Java values. The installed pgJDBC driver's getMetaData() uses Parse/Describe on this unexecuted statement. PostgreSQL checks columns, aliases, grouping and parameter compatibility. No candidate execute call or result fetch occurs. Roll back and release the connection on success or failure.
5. Only successful validation creates an immutable `ValidatedQuery` containing the described SQL and separate bindings. Access checks propagate denial. PostgreSQL failures map by SQLSTATE to sanitized reasons, including ACCESS_DENIED. No SQL, values or driver diagnostics are returned on rejection. F018 must never retry denied access.

### Trade-offs and boundaries

The first implementation reconstructed SQL and tracked Java equivalents of PostgreSQL column scopes and types. It rejected common read queries including aggregate FILTER and moving averages. Removing that code costs a database round trip and a short-lived connection after discovery. Checking only the outer statement would miss [writes inside WITH](https://www.postgresql.org/docs/17/queries-with.html) and [side effects from functions](https://www.postgresql.org/docs/17/functions-admin.html#FUNCTIONS-ADVISORY-LOCKS). Java still owns those checks.

Supported examples include joins with ON or USING, nonrecursive CTEs, subqueries, set operations, DISTINCT ON, grouping sets, ROLLUP, CUBE, CASE, FILTER, percentile aggregates, ranking, explicit moving windows, CURRENT_DATE with simple intervals, date truncation, extraction and common string and numeric operations. See QueryCheck for the exact allowlist. Bind filter data and limits. Numeric formulas and supported interval or date units can use literals.

This remains a deliberately bounded PostgreSQL subset. Examples outside it include wildcard projections, recursive CTEs, named window definitions, comments, arbitrary functions and syntax the parser cannot represent faithfully. Parse/Describe does not prove runtime success, future access, cost or business correctness. F009 must check access again, use the same restricted reader, search path and parameter types, handle schema drift and enforce 30 seconds and 10,000 returned rows. F015 checks analytical correctness. F008 exposes no HTTP endpoint.

## Manual checklist

Start Docker and use JDK 25 from `backend/insightflow-app`. The first Maven run needs dependency access. No Gemini key is required.

- Run `./mvnw -Dtest=SqlValidatorTest,SchemaDiscoveryTest,QuestionApiTest test`. In `replacesOnlyTheOwnersAnswerAndDeletesItOnRetirement`, inspect the executed SQL and typed bindings. Expect descending placed_at and id with a separate INTEGER 5. In `refreshesPromptAndNeverExecutesCandidates`, expect acceptance with the new quoted column, UNKNOWN_OBJECT after removal and rejection of the fixture DELETE.
- Inspect `acceptsAnalyticalReads` and `validatesBoundFilterAndReplace`. Check the moving average, 30-day interval, median, DISTINCT ON and bound FILTER. The division-by-zero projection should pass description because the expression never runs.
- For a failure experiment, compare the valid window with the pg_sleep window in `rejectsUntrustedStatements`. The latter must be rejected before any interaction with the description pool. Inspect `describesOnlyAndRollsBackOnPermissionFailure` for ACCESS_DENIED and connection cleanup.
- In `rejectsInvalidGroupingAndRecovers`, PostgreSQL rejects a non-grouped column next to COUNT(*). The next valid statement succeeds. In `checksFiltersHavingAndWindowOrder`, swapped timestamp and integer parameters fail. Verify no raw SQL or values appear in application logs.

**Interview question.** Why check functions and sources before Parse/Describe, and what can still fail between description and execution?

## Verification on 2026-12-21

The superseded implementation passed 125 tests. For the revised design, `./mvnw -o -B -ntp spotless:apply -Dtest=SqlValidatorTest,SchemaDiscoveryTest test` passed all 88 focused tests before additional permission and rejection coverage.

Final `./mvnw -o -B -ntp spotless:apply clean verify` passed 148 tests including 84 validator cases, with zero failures, errors or skips. PostgreSQL and Redis Testcontainers, offline model fixtures, architecture checks, packaging, Spotless and JaCoCo reporting passed. No live Gemini or browser checks were run because the prompt and client contracts were unchanged.

## Acceptance

The developer explicitly accepted the revised F008 on 2026-12-21 and will push and merge the branch. Validation adds a database round trip and supports a bounded SQL subset. F009 bounded execution is next for discussion. Recheck access and handle schema changes between validation and execution.
