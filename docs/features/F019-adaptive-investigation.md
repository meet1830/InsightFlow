# F019 · Adaptive investigation

**Done · 2026-12-24 · M3 · R3, R4**

Depends on [F018 SQL correction](F018-sql-correction.md), merged in #29. Reuse [F017 lifecycle](F017-investigation-lifecycle.md) and [F016 evidence](F016-charts-and-evidence.md). On 2026-12-24 the developer approved the sequential workflow and shared budget and requested the existing query limits for intermediate results to reduce premature stops. The developer approved option A on 2026-12-24 before implementation. Compact observations limit exposure while a fresh aggregate can continue a large investigation.

## Goal

For “Revenue fell in Maharashtra. Should we increase marketing spend?”, first compare revenue, distinct orders and revenue per order across the requested periods. Let the observations determine what to check next. If revenue held steady, stop and show the comparison. Keep these examples in fixtures, with no Java rules specific to revenue or geography.

Defer narrative synthesis and claim citations to F020, direct replies to F021 and live quality measurement to F022. Exclude parallel queries, new orchestration dependencies and automatic expansion of the business objective.

## Workflow

1. Extend the first typed generation response to distinguish a complete lookup from a premise check. Keep definition and clarification paths. A lookup ends after its table. A premise check starts a sequential loop in the existing worker. Preserve the intended step during correction.
2. After a check, ask the model for one typed action using the original objective, fixed glossary snapshot, refreshed schema and bounded prior observations. It can finish, report insufficient evidence, request clarification or permission, or propose one dependent query with a short purpose and reference to an earlier check. Reject unknown actions and invalid references. Keep SQL generation in this decision call.
3. Give every intermediate SQL query the same 10,000 returned rows and 30-second statement timeout as a lookup, subject to the remaining investigation time. Retain the returned table privately. Exactly 10,000 rows can be complete. Mark overflow as truncated.
   - **Approved option A.** Treat observations as untrusted. Send only safe, complete synthetic numeric and date summaries that fit the model input allowance. Exclude detail records, identifiers, free text and real company results. Numeric types alone cannot establish safety.
   - Limit direct summaries to 10 rows, 8 columns and 4 KiB per check. If the summary is too large or the result is truncated, send only safe metadata such as returned row count, truncation and an omission reason. Allow the model to request a narrower aggregate over the original source within the remaining checks. Charge it as a normal check. Never infer totals from a prefix. If essential evidence remains unavailable, explain the limitation.
4. Require a scope decision before a follow-up. A proposed new objective or uncertain scope ends the version with a question. Use Edit to authorize a revised objective in a new version. Never execute SQL accompanying a permission request. A model can misclassify business intent, so test scope drift separately from access and SQL safety.
5. Recheck analyst access, cancellation and remaining budget before each operation. Apply normal binding, fresh F008 validation and restricted F009 execution to every candidate. Stop repeated SQL with identical typed bindings. Keep F018 correction eligibility and sanitized feedback. Never repair denials.
6. Show check number and stage in private SSE snapshots. Keep rows, SQL and reasoning out of events. Extend the owner-only version snapshot with ordered checks, each with its purpose and existing table evidence, and a clear stop reason. Reuse the table and SQL views. Preserve old single answers. Save completed checks together on normal stops including insufficient evidence, permission requests and count exhaustion. Label incomplete work explicitly. Preserve F017 failure, timeout, cancellation and restart behavior with no late evidence writes.

## Approved budget and trade-offs

Allow three analytical checks (premise plus two leads), one shared correction and at most four candidate validations and four execution attempts per version. Allow five logical model calls including one possible final stop decision and the correction. Charge before dispatch. After three checks allow only a stop decision, never another query. Report budget exhaustion if more work is needed. Preserve the 90-second deadline including queue time, 15-second transport limit including F018 5xx retries, 30-second statement limit and 10,000 rows per query. These initial ceilings are unmeasured. The deadline can end work sooner.

A fixed plan is easier to replay but cannot respond to unexpected results. Separate planner and SQL calls simplify individual prompts but consume additional time on each lead. Recommend combining the decision and candidate in one response. Small summaries limit provider exposure and can prevent useful categorical drill-downs. A larger budget permits deeper exploration while occupying one of two workers longer.

## Observable acceptance checks

Use deterministic gateway fixtures with real PostgreSQL. Inspect the observation received before selecting the fixture reply. Compare tables with independent SQL.

- Ask “Latest five orders” and expect one generation and one execution on success. A direct definition runs no SQL.
- Hold the question and first SQL constant. Start with 100 orders averaging ₹100. Compare 80 orders averaging ₹100 against a separate fixture with 100 orders averaging ₹80. Both yield ₹8,000. Verify the first leads to an order volume breakdown and the second to a value or refund check. Withhold marketing data and show the attribution gap.
- Supply unchanged revenue, missing observations and an empty table. Verify distinct stop reasons and no unsupported follow-up. Propose an unrelated expansion and verify a visible question with zero expansion queries.
- Exercise 11, 10,000 and 10,001 rows. Verify only the last is truncated. For oversized model input, verify no row payload reaches the provider and a fresh aggregate can continue the investigation within budget. Test the statement timeout and an earlier overall deadline separately.
- Correct one failed check, then cause another correctable error. Verify no second repair. Force duplicate candidates, a write and excessive steps. Assert exact call counts, no unsafe execution and visible stop or failure status.
- Cancel, expire the deadline and revoke access between checks. Verify no subsequent dispatch or late answer. Test foreign reads, streams and cancellation. Reconnect the browser and reopen both legacy answers and multi-check history without replay. Check that excluded values never reach follow-up prompts, logs or SSE.

## Implementation walkthrough

- `SqlGenerator` uses `sql-generation-v10`, `investigation-v1` and `sql-correction-v2`. The typed CHECK response requires an in-scope declaration and a purpose. Subsequent checks reference a prior check by number. CLARIFICATION cannot contain SQL. The model still has to recognize a change of objective.
- `Analysis` runs inside one F017 job. Each iteration ends the run, completes a check or consumes the one correction. This bounds work even if the model keeps asking for queries. A fourth proposed check stops before validation. The final review can finish without another execution.
- `QueryCheck` classifies aggregate projections using the parsed query. The demo allows compact COUNT, SUM and AVG results with optional date_trunc periods. Unsupported expressions, detail rows, large results and truncated previews trigger omission. A fallback query must have an eligible aggregate projection. It runs against PostgreSQL with fresh validation. Each query sees current committed data, so source changes between checks can affect comparisons.
- Only the synthetic demo enables `analytics.synthetic` by default. Without this setting the first check is retained and analysis stops before sharing observations. Never point the demo at private data. Projection checks do not provide anonymization or prove that a new query preserves every intended filter.
- The existing version GET returns the first TABLE with optional `check` and `investigation`. The latter holds `stop`, optional `clarification` and ordered `following` tables. Legacy snapshots require no migration. SSE uses numbered stages such as `REVIEWING_1`. React renders the dependency, definitions, assumptions, chart when applicable, rows, SQL and bindings for each check. Hard failures, cancellation and timeouts retain the version status without partial snapshots.

## Manual checklist

1. Follow the [demo setup](../DEVELOPMENT.md#run-the-demo) with a Gemini key in the ignored root `.env`. Run `docker compose up --build` and sign in at http://localhost:8081 as a demo analyst. Live calls consume quota.
2. Ask “Show the latest five order IDs by placement time descending, breaking ties by descending ID.” Expect 14, 13, 15, 12, 11 and a single table.
3. Ask “Investigate why captured payments fell for completed Maharashtra orders in November 2026 versus November 2025, using Asia/Kolkata order dates. First check captures and distinct orders per month. If order counts held steady, investigate settled refunds. Can marketing spend explain the change?” Check ₹550 and ₹481 in captures and one completed order per period. Settled refunds total ₹240.50 in November 2026. There is no marketing attribution table. Inspect the actual checks and stop reason. F020 will add narrative findings.
4. Reopen the saved version and expand SQL for each check. Confirm reopening does not run another query. Try the bookmarked URL as another analyst and expect no evidence.
5. Repeat the investigation and cancel during review. Expect cancellation without a late table. Retry creates a new version. If asked to expand scope, use Edit to authorize the change.
6. For a deterministic failure experiment from `backend/insightflow-app`, run `./mvnw -Dtest=QuestionApiTest#sharesOneRepairAcrossThreeChecksAndStopsBeforeFourth test`. Expect one repair, three completed checks and a budget stop. Run `./mvnw -Dtest=QuestionApiTest#choosesDifferentLeadsForTheSameRevenueDecline test` to reproduce the two branches without live calls.

**Interview question.** How can you allow a corrective query and an aggregate fallback while proving the maximum number of model calls and preventing a truncated preview from becoming a total?

## Automated verification · 2026-12-24

- Passed `./mvnw -o -B -ntp spotless:apply clean verify` in `backend/insightflow-app`. All 250 tests passed with zero skips, including 44 question API tests. The initial run exposed incorrect error precedence for a repeated invalid correction. Restored the validation error and reran the suite.
- Passed `npm run verify` in `frontend`. Type checking, lint, formatting, 42 tests and production build passed. An initial test incorrectly expected progress after navigation. Restricted the numbered progress assertion to the active stream. Vite warns about the 526.84 kB chart chunk.
- Passed `git diff --check`. Reviewed changes including the new analysis service and feature record.
- Skipped live Gemini evaluation and manual browser acceptance. Offline fixtures test the application's behavior for scripted model decisions. They do not measure the model's ability to identify a premise, choose a useful lead or recognize scope changes. The two revenue datasets exercise evidence-dependent branching. Live marketing attribution and the exact interpretation of the example remain manual checks.

## Acceptance · 2026-12-24

The developer accepted F019 and will push and merge the local commit. Live Gemini quality remains unmeasured. F020 covers evidence-backed findings and F022 covers model evaluation.
