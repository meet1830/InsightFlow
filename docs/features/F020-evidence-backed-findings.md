# F020 · Evidence-backed findings

**Done · 2026-12-24 · M3 · R4, R5**

Depends on [F019 Adaptive investigation](F019-adaptive-investigation.md), merged into main. Reuse [F012 definition retrieval](F012-definition-retrieval.md) and [F016 charts and evidence](F016-charts-and-evidence.md). The developer explicitly approved both proposals on 2026-12-24. Structured references keep numbers verifiable within the existing budget. Partial results preserve useful evidence after ordinary query failures.

## Goal

Let an analyst read what the investigation measured, inspect the exact evidence and see what remains uncertain before acting. For example, if sales total 8,000 across 80 orders, link each figure to its own result cell. If campaign attribution is missing, explicitly say the results cannot establish whether more marketing would raise sales.

Keep simple lookups and definition answers unchanged. Exclude new data sources, larger model inputs, new query budgets, conversational revisions (F021), live benchmarking (F022) and reports (F023).

## Decision 1 · How should we verify findings?

Recommend extending the existing final decision (including insufficient evidence) with optional structured findings. Let the model select cells from complete F019 summaries by check, row and column. Java resolves them against the same version, supplies exact values and labels, and renders observations or comparisons using fixed wording. Require compatible measures and clear period context for comparisons. Fall back to separate observations when comparability is unclear. Initially show derived figures only when SQL returned them.

Link each value to its highlighted table cell. Keep definitions as used, assumptions, SQL and bindings with the check. Save the findings and limitations in the private version. Keep SSE limited to progress. Preserve the five-call ceiling, deadline and existing summary restrictions.

Keep possible explanations in a separate hypotheses section phrased as questions to investigate. Allow no uncited figures or causal assertions there. Explain missing evidence under limitations. If a reference is invalid, null, omitted or truncated, omit the affected finding and explain the gap. Keep the tables available even when synthesis fails.

Free-form prose with check links reads more naturally but a valid link can accompany an invented number. A separate synthesis call adds time and could exceed the approved budget. Structured rendering limits expressiveness and verifies values only. The analyst still needs to inspect whether the query measured the right thing.

## Decision 2 · What survives a failed check?

Today Analysis.calculate throws on an unrecoverable follow-up validation or execution error, losing earlier tables. Recommend saving earlier successes as an explicitly incomplete investigation when an ordinary follow-up query fails after applicable correction. Show the failed check number, safe reason and what could not be established. Skip further generation. Preserve existing hard stops for access or policy denials, cancellation, timeout, restart and infrastructure failure. Never publish late results.

Keeping only a failure notice simplifies persistence but prevents inspection of successful checks. Saving after every step would also cover interruptions and would broaden F017 recovery semantics.

## Observable acceptance criteria

- Extend QuestionApiTest's two sales fixtures. With the same 8,000 total, distinguish fewer orders from lower value per order. Link every measured number to the correct saved cell. Treat any baseline supplied only by the analyst as an assumption.
- Withhold attribution. Show the limitation and no causal conclusion or unsupported spending recommendation. Keep hypotheses visibly separate.
- Inject a fabricated reference, a missing cell and a truncated result. No unsupported figure or inferred total appears. Empty results and budget stops explain the missing evidence without extra calls.
- Fail a second check after exhausting correction. The first table remains inspectable, the second is marked failed and the answer is incomplete. Cancellation and denials expose no partial snapshot.
- Extend Workspace.test.tsx to follow citations across checks and display limitations. Reopen after changing data and glossary wording. Original values, definitions and assumptions remain unchanged. Another analyst cannot access them. Legacy answers still open.

## Implementation and learning notes

- The existing generation reply accepts optional selections on FINISH and INSUFFICIENT. The investigation-v2 prompt requests one-based check, row and column indices. An optional earlierRow points within the same column. A malformed review response now reports REVIEW_FAILED. This adds no calls, dependencies or database migration.
- Analysis supplies the ordered observations and answers from the same run. Findings resolves up to twelve selections. It rejects omitted summaries and missing, null, truncated or nonnumeric evidence. It compares exact decimals only with a single temporal column, distinct periods and an earlier date or timestamp. Ambiguous comparisons become separate observations. The model can select a question about volume, mix, timing or acquisition. Unknown hypothesis text is ignored.
- The private version stores investigation.findings with measured values, optional hypothesis and limitations. React checks values against the saved cells before rendering links. Eligible summaries fit on the first results page. Each link targets a table cell by check, row and column. Older snapshots can omit findings. Each table retains its original definitions, assumptions, bindings and SQL.
- A completed worker can return an incomplete analysis. VALIDATION_FAILED, EXECUTION_FAILED and REPAIR_FAILED identify the failed step after the last successful table. Only the public check objective and safe failure category are shown for that step. Cancellation, timeout, access denial and infrastructure failures retain the earlier lifecycle. Progress events carry no evidence.
- A verified value establishes what the query returned. The analyst still checks filters, units, grouping, aliases and the business meaning of the comparison. The model chooses relevance and identifies missing attribution. A missing or incorrect selection can limit the explanation. Live spot checks are recorded below. They are not a benchmark.

**Interview question.** Why can a valid citation prove the value of a result cell while leaving the business conclusion uncertain?

## Manual checklist

1. Follow the [demo setup](../DEVELOPMENT.md#run-the-demo) with the synthetic dataset and a Gemini key in the ignored root .env. Start with `docker compose up --build` and sign in as a demo analyst at http://localhost:8081. Live calls consume quota.
2. Start with the [live two-check example](#live-retest). Confirm both payment figures, both order counts and the refund. Then test missing attribution separately. Ask “Investigate why captured payments fell for completed Maharashtra orders in November 2026 versus November 2025 using Asia/Kolkata order dates. Compare monthly captures and distinct orders. If order counts held steady, check settled refunds. Can increased marketing spend help?” Look for ₹550 then ₹481 in captures and one completed order per period. If checked, November 2026 settled refunds total ₹240.50. Confirm the answer acknowledges missing attribution and offers no unsupported causal claim. Any hypothesis should appear separately.
3. Follow each measured value to the highlighted row and column. Inspect the check purpose, SQL, assumptions and any glossary wording. Change a referenced demo term, reopen the original version and check the old wording and values. Restore the term. Another analyst must not see the saved answer.
4. Try a simple lookup for the latest five order IDs. Expect one table. Open a pre-F020 answer if available. Cancel an active investigation and check that no late evidence appears.
5. For a repeatable failure experiment with Docker running, use `./mvnw -o -Dtest=QuestionApiTest#keepsOnlyCompletedChecksWhenRepairedExecutionStillDividesByZero test` in `backend/insightflow-app`. The scripted second check and its repair both divide by zero. Expect the first table, EXECUTION_FAILED and the unverified objective without a failed table.

## Initial automated verification · 2026-12-24

- Passed `./mvnw -o -B -ntp spotless:apply clean verify` in `backend/insightflow-app` with Docker PostgreSQL. Tests run: 256, Failures: 0, Errors: 0, Skipped: 0. Includes 47 question API tests and three focused findings tests. An intermediate build failed on ambiguous Summary imports in FindingsTest. Explicit imports fixed compilation before the full rerun.
- Passed `npm run verify` in `frontend` including type checking, lint, formatting, 45 tests and production build. Vite still warns about the 526.84 kB chart chunk.
- Reviewed the diff and new files. Passed `git diff --check`.
- Skipped live Gemini calls and manual browser acceptance. Deterministic tests verify application behavior with scripted decisions. They do not establish live model quality.

## Changes requested · 2026-12-24

Three live questions stopped after the first table. Demo logs recorded INVALID_OUTPUT for the review. The refund query also joined payments by primary key and multiplied amounts across items.

### Diagnosis and changes

- The first and third pasted tables had eligible summary shapes. The demo logs showed the model gateway rejecting investigation-v2 output. An isolated live reproduction returned findings with empty usedRefs and assumptions plus inScope. The shared reply parser rejected those fields and converted the failure to INSUFFICIENT. A separate generation omitted usedRefs with an empty glossary.
- Accept empty placeholders on terminal replies. A terminal inScope flag cannot authorize SQL. Keep rejecting mixed SQL and stop decisions. Only allow omitted CHECK references when no definitions matched. An invalid review now returns REVIEW_FAILED with the completed tables and a retry explanation. Missing evidence remains a separate outcome.
- The second pasted query joined orders.id to payments.id, then repeated the one matching ₹200 capture across two order items. Changing only the key would still duplicate both payments. For simple investigation SUM and AVG projections over base tables, MeasureJoins checks that each joined source is reachable from the measure through declared single-column foreign keys in the join conditions. Unproven joins use the shared correction to request separate detail checks. This conservative check can reject legitimate composite or unconventional joins. It does not prove correctness for derived tables, arbitrary expressions or every count. Existing SQL policy and ordinary lookups remain unchanged.
- The updated prompts encourage related measures together, independent detail checks separately, conditional follow-ups and one-based citations. A question can finish with fewer queries than requested if the first check already covers the measures. Reopen preserves old results. Use Retry for a fresh analysis.

### Live retest

The final spot check used gemini-3.5-flash-lite with the synthetic V1 demo fixture and an empty glossary. A temporary integration test enabled the live gateway separately from normal CI and submitted questions via the question API against isolated PostgreSQL and Redis containers. No live harness or diagnostic logging remains in the application.

> Investigate completed Maharashtra orders for November 2025 and November 2026 only, using Asia/Kolkata order dates. Check monthly captured payments and distinct orders together. Then run a separate check for total settled refunds for November 2026 orders. Report all three measures.

- This question finished in two checks and three model calls. Findings included 550.00 and 481.00 in captures, one distinct order each month and 240.50 in settled refunds. Some cells appeared both individually and in comparisons.
- “Investigate completed Maharashtra orders for November 2025 and November 2026 only. In a single check compare monthly captured payment totals and distinct order counts by Asia/Kolkata order month. Report both comparisons and stop.” finished with two comparisons after one check.
- “Investigate whether completed order volume changed in Maharashtra. Compare only November 2025 and November 2026 by Asia/Kolkata order month. Check monthly order counts and conclude.” failed during initial model generation with INVALID_OUTPUT. The original order-only wording produced one order per month on earlier runs. Other attempts during diagnosis returned empty tables, skipped conditional refunds or omitted citations. These are variable model decisions. Do not treat a finish status as proof of coverage or correctness.

### Verification after changes

- Passed `./mvnw -o -B -ntp spotless:apply clean verify` with Docker. All 264 tests passed with zero skips. Three new regression cases initially failed because the fixture used unquoted returns. Quoting the identifier and serializing the fixture SQL with Jackson let the tests exercise the intended validation. All 51 question API tests passed, including the ₹481 and ₹240.50 replay and the three incorrect join cases.
- Passed `npm run verify` including 46 tests and the production build. The existing chart chunk warning remains. Passed `git diff --check`.
- Built and refreshed only the local backend and frontend with Docker Compose after confirming zero queued or running jobs. Both reported healthy. Browser acceptance remains with the developer.

## Original attribution question · Changes requested · 2026-12-24

The developer confirmed all three earlier checks worked but the original combined question failed with “The model could not generate a query. Try again.” The two latest failures in the running demo were INVALID_OUTPUT during GENERATING. A live reproduction with the exact user wording returned a CHECK carrying a free-text hypothesis before the first execution. This failed the shared reply constructor. Demo logs do not retain model payloads, so they cannot identify which field failed in each prior attempt.

For every CHECK, discard premature hypothesis and gap text at decoding. Keep all query fields subject to the existing checks, require explicit scope and reject premature numerical findings. The discarded text cannot enter the next observation, saved findings or user-facing explanation. The new prompts distinguish a pending measurable condition from unavailable causal evidence. No new retry, metric, SQL template or question matcher was added.

The query and evidence paths use catalog relationships and returned values. The system still uses curated hypothesis questions, a marketing-specific attribution message and prompt examples. The model selects which apply. The fixed wording limits unsupported claims but cannot guarantee the model selects the right checks. Test the original question with Retry or as a new submission. Expect cited measures and an attribution limitation. An insufficient-evidence conclusion can be appropriate when the measured parts are visible.

Two review replays also exposed dependent CHECK replies omitting the assumptions array. Treat this as no assumptions reported for that check. Preserve earlier per-check assumptions. Keep rejecting nonempty clarification points without assumptions. Missing glossary references remain invalid when terms matched. Tests cover the observed response shapes, including missing assumptions on the refund query, ignored speculation, invalid scope and premature citations.

### Original question live verification

The final two submissions used the exact reported question, gemini-3.5-flash-lite, sql-generation-v12 and investigation-v4 in separate saved versions against the synthetic demo test database with no glossary terms. Both produced a table, cited 550.00 and 481.00 and returned INSUFFICIENT with the marketing attribution limitation. The first ran two checks but only cited the payment comparison. The second ran one check and included three comparisons. Neither encountered the reported initial decoding failure. The model still varies in following conditional instructions and choosing citations. These spot checks do not establish reliable coverage. Earlier diagnostic attempts included invalid output, an invalid binding, clarification and a skipped follow-up. The temporary live harness and response-shape diagnostics were removed.

Passed `./mvnw -o -B -ntp spotless:apply clean verify` with 268 tests, zero failures, errors or skips, including 52 question API tests. The scripted attribution replay verifies both checks and all expected figures. Passed `git diff --check`. Rebuilt and refreshed the local backend with no active jobs. Docker reported healthy. No further frontend changes or frontend rerun in this revision.

## Acceptance · 2026-12-24

The developer explicitly accepted F020 and will push the local commit and merge it into main. F021 Conversational reanalysis is next. Carry variable conditional follow-ups and incomplete citation coverage into F022 evaluation. The join guard covers simple aggregates, and the hypothesis vocabulary remains limited.
