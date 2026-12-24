# F015 — Analytical correctness

**Done · M2 Explain and remember · R2, R3, R5 · 2026-12-24**

Depends on [F005](F005-schema-discovery.md) and [F014](F014-clarification-and-learning-in-chat.md), accepted and merged. The developer approved Option A on 2026-12-22. Keep one generation call to avoid extra latency and retry handling while establishing a correctness baseline.

## Acceptance · 2026-12-24

The developer retested the updated demo, confirmed it was working and explicitly accepted F015. The final backend uses `sql-generation-v9`. All 215 offline tests passed. The live results below distinguish successful response decoding from SQL execution and numerical correctness.

**Remaining limitations.** Declared status choices guide interpretation but cannot guarantee correct mapping. Unsupported SQL can still return 422. F018 covers bounded correction of eligible errors and F022 covers broader live evaluation. F016 Charts and evidence is next after merge.

## Goal

Demonstrate that an analyst can inspect and reproduce joins, annual totals, ratios and rankings from the question workspace. A query can pass validation and execute successfully while counting the same money twice.

## Approved approach

Extend the general guidance in `SqlGenerator` to identify what one row represents before joining, aggregate independent detail sets to a common level, handle missing values and zero divisors explicitly, and use precise periods and stable ordering. Keep metric choices in the question and retrieved glossary. Preserve F014 assumptions and alternatives, F008 validation and F009 bounded execution.

Use deterministic model responses in offline integration tests. Submit questions as an analyst through the existing workflow, check the context sent to the model, and compare returned rows, values, ordering and cited definitions with independent PostgreSQL calculations on [F004 fixtures](F004-analytics-source-and-fixtures.md). Use different calculation strategies for candidate and reference SQL, such as grouped joins versus correlated sums. Cross-check known totals from `AnalyticsTest`.

Fixtures exercise the application with known SQL. They cannot establish whether Gemini generates correct SQL. Separately run paraphrased questions on synthetic data during manual testing and record execution and numerical agreement separately.

Prompt changes alone would leave regressions hard to detect. A runtime second calculation would need a trusted formula for every question and add database work. Keep reference SQL in tests. Exclude question-specific templates, runtime semantic guarantees, charts (F016), automatic repair (F018) and the broader benchmark (F022).

## DataAgent alternative

[DataAgent’s SQL review](../DATAAGENT_REFERENCE.md#sql-validation-execution-and-repair) uses a separate model call before execution. Its [review checklist](https://github.com/spring-ai-alibaba/DataAgent/blob/27e7baa85db868a7364a977031f8f705d5988f1c/data-agent-management/src/main/resources/prompts/semantic-consistency.txt#L37-L52) covers grouping, join duplication, denominators, time boundaries and alignment with the requested measure. A rejection can trigger regeneration. This can catch plausible but wrong SQL before execution, though the reviewer can share the generator’s mistake or reject a correct query.

Use those checks within the existing generation call and as test cases. A separate reviewer adds latency, model cost and decisions about rejection, timeout and retries. Revisit bounded review alongside F018 and compare both approaches on unseen questions in F022 using numerical agreement, false rejections, latency and cost. Keep independent reference calculations either way.

## Acceptance checks

1. **Revenue and duplicate joins.** Define net revenue as captures less settled refunds for completed orders, attributed to order date. Compare Maharashtra by month for June through November 2025 and 2026, then group the same two windows by calendar year. Expect November ₹550 and ₹240.50 respectively, and window totals ₹1,050 and ₹740.50. Retain orders without refunds. As a failure experiment, join order 12's two captures directly to its two refunds. The four pairs yield ₹481 instead of ₹240.50. The comparison must flag this executable answer.
2. **Dates.** Use Asia/Kolkata for these examples. Include June 1 at local midnight and exclude December 1 at local midnight in each window. Add isolated test rows where boundary coverage is missing. Verify the displayed periods and bound timestamps agree.
3. **Ratios and ranking.** For completed orders, divide settled returned units by purchased units per category using decimal arithmetic. Omit zero denominators, retain zero returns with positive purchases and sort by unrounded rate descending then category ID ascending. Exercise exact ties and rates that round alike.
4. **Business meaning.** Ask for the five most ordered products in Maharashtra in 2025. Show the assumed measure and eligibility, product ID, name and value. Compare units and distinct completed orders via Edit, breaking ties by product ID ascending. Use a fixture where the measures change the order. Verify a changed shared definition affects a fresh answer and the previous version retains its original evidence.

## Implementation walkthrough

1. `SqlGenerator` sends `sql-generation-v9` with the discovered schema and current glossary snapshot. It gives guidance on measures, joins, denominators, rankings and reporting windows. Quoting catalog table names avoids collisions with parser keywords such as `returns`.
2. `QueryCheck` now allows PostgreSQL `timezone(?, timestamp_column)` with the existing recursive argument checks. A local June 1 midnight order falls on May 31 in UTC. Convert the instant before grouping and filter with offset-aware bounds. PostgreSQL still describes the statement before restricted execution.
3. `QuestionApiTest.AnalyticalAnswers` submits deterministic model responses through the authenticated API and compares ordered rows with separate SQL on PostgreSQL. Extra test records cover December 1 midnight, a 50.1% rate versus two 50% rates and multiple lines of the same product on one order. These records exist only in tests. No API, UI, demo dataset or database migration changes.

## Manual checklist

Set `GEMINI_API_KEY` in the ignored root `.env`, run `docker compose up --build` and sign in at [localhost:8081](http://localhost:8081) with a demo analyst. Use the original synthetic fixtures and a disposable glossary. Live requests consume model quota. For each answer record whether SQL executed and whether the values agree separately. Inspect SQL, parameters, assumptions and cited definitions.

1. Save **Net revenue** as “Captured payments less settled refunds per completed order, attributed to order date in Asia/Kolkata, in INR.” Ask “Show monthly net revenue in Maharashtra for June through November in both 2025 and 2026.” Expect 12 rows, ₹100 each except the two November totals above. Edit to request totals by year for those same windows. Verify ₹1,050 and ₹740.50 and the local bounds.
2. Ask “Rank categories by settled returned units divided by purchased units for completed orders. Exclude categories with no purchases. Break ties by ascending category ID.” Expect Books (2) and Clothing (3) at 50%, then Home (1) at 0%. Sports (4) should be absent.
3. Ask “Top five most ordered products by units in completed orders in Maharashtra in calendar 2026. Break ties by product ID ascending.” Expect Mug 3, Atlas 2, Cap 2, Lamp 1 and Vase 1. With a shared **Most ordered** definition of “Distinct completed orders”, edit the question to remove “by units” and use the shared definition. Expect counts 3, 1, 1, 1, 1. Reopen the original version and verify its counts. The extended 2025 automated fixture also changes the winning product.
4. Paraphrase a question without changing its constraints and compare the results again. Record any disagreement even if the query executed.

### B2 manual retest

Use the settled-only net revenue definition in step 1. Keep each question in a fresh conversation. Verify the chosen assumptions and bound values alongside the numbers.

- Ask “Give successful payments.” Expect a visible interpretation of successful as captured. For the original fixture there are 16 captured payment records, excluding failed payment 14. A payment-only request does not impose a completed-order filter.
- Ask “Show payments with the other status.” Without a prior point of comparison, expect a clarification offering captured and failed. Use Edit to specify failed and expect payment 14. A fabricated status and an unexplained empty result constitute a failure.
- Repeat Q13 from step 1. For Q15 ask “Compare net revenue in Maharashtra for November 2025 and November 2026. Include the amount and percentage change.” Expect ₹550, ₹240.50, −₹309.50 and −56.27%.
- For Q17 ask “Calculate the average order value in Maharashtra from June through November 2026 by dividing net revenue by the number of completed orders.” Expect ₹740.50 divided by six, or ₹123.42 rounded. No output column hints should be needed.

### Failure experiment

Run this read-only calculation in `docker compose exec database psql -U analytics_reader -d insightflow_analytics`.

```sql
SELECT count(*) AS pairs, sum(p.amount - r.refund) AS incorrect_net
FROM payments p
JOIN order_items i ON i.order_id = p.order_id
JOIN returns r ON r.item_id = i.id
WHERE p.order_id = 12 AND p.status = 'captured' AND r.status = 'settled';
```

Expect four pairs and ₹481. Each side occurs twice. The correct result is ₹481 captured minus ₹240.50 refunded. This control is also covered by `AnalyticsTest`.

**Interview question.** Why can a query pass PostgreSQL validation and still double revenue, and why would summing distinct amounts fail for two legitimate payments of equal value?

## Initial verification

- Initial backend runs exposed two issues. JSqlParser rejected the bare table name `returns` in qualified queries. The generation instructions and SQL fixtures now use quoted catalog names. A second run exposed different text representations of numeric zero. The reference reads typed JDBC values before converting them to the API representation, preserving precision.
- Passed in `backend/insightflow-app` with `./mvnw -o -B -ntp spotless:apply verify` on JDK 25 with PostgreSQL and Redis Testcontainers. All 186 tests passed with no skips. Reviewed the diff and ran `git diff --check` successfully.
- Initial live Gemini and browser checks were deferred to manual acceptance. Deterministic gateway fixtures exercise the application and reference calculations with known SQL. They cannot measure how often the model generates correct SQL. No frontend or API contract changes.

## Changes requested · 2026-12-22

The developer reported repeated HTTP 422 validation failures for both monthly revenue and category rankings. The supplied request ID confirms successful v4 model decoding followed by rejection. The backend does not log generated SQL.

### Diagnosis and changes

On the synthetic database, Gemini generated unbound status strings, unsupported date formatting, repeated time-zone expressions with missing bindings, misordered statuses and literal zero thresholds. These are observed reproductions. The original rejected SQL is unavailable.

- The developer approved testing a fix pairing filters with values before validation. The v7 prompt requests named parameters, such as `status = :orderStatus`. Spring JDBC expands each occurrence to a placeholder and the corresponding typed value in SQL order. Duplicate names in the supplied list, unknown names, mixed binding styles and unused names fail closed. Existing positional responses still go through the validator. No values are interpolated.
- The prompt specifies reporting bounds on the original timestamp and ordinal grouping to avoid repeating parameterized expressions. Validation recognizes calendar aliases and accepts a known Java zone ID as the first argument of two-argument `timezone`. The timestamp expression still receives recursive checks and PostgreSQL resolves the function signature.
- Allow the specific nonempty aggregate guard `HAVING SUM(...) > 0` or `HAVING COUNT(...) > 0`. Other thresholds, including an outer `WHERE total > :zero`, still require bindings. Invalid queries receive no automatic retry.
- For another 422, match its request ID in `docker compose logs backend`. The validator logs the stage and rejection category only. Neither SQL nor parameter values belong in logs.

### Live diagnosis and retest

The developer authorized two batches of up to six calls. The temporary diagnostic used Gemini 3.5 Flash Lite, a 25-second timeout, the synthetic PostgreSQL schema, the checklist revenue definition and the two reported questions. The demo timeout remains 15 seconds. Each attempt used one generation call. The diagnostic harness was removed after the runs.

| Prompt | Revenue | Category rate |
| --- | --- | --- |
| v4 | Rejected at parsing | Provider unavailable |
| v5 | Parameter mismatch | Parameter mismatch |
| v6 | Parameter mismatch | Parameter mismatch |
| v7, first pair | Provider unavailable | Provider unavailable |
| v7, second pair | Rejected literal zone before zone support | Executed with Books 50%, Clothing 50%, Home 0%, in order |
| v7, last pair | Provider unavailable | Provider unavailable |

All 12 authorized calls were used. The API regression replays the second v7 revenue query with its bindings supplied out of order and checks 12 rows and both November totals. Fresh generation after the zone fix was unverified at that stage. These diagnostic runs do not estimate model accuracy.

Use **Retry** on the two failed questions after the backend update. Prior failed versions remain in history. Follow the manual checklist above and verify the actual totals even when execution succeeds.

### Verification after changes

- Passed `./mvnw -o -B -ntp spotless:apply clean verify` from `backend/insightflow-app` with 201 tests, zero failures, errors or skips. This includes the API replay, repeated and out-of-order names, mixed or unused parameters, zone validation, date aliases, aggregate guards and redacted diagnostic logs. Reviewed the diff and passed `git diff --check`.
- Rebuilt the local backend with `docker compose up -d --build --no-deps --wait backend`. Startup failed because the database container was absent. Recovered with `docker compose up -d --wait` using the existing volumes. All five long-running services reported healthy. Sign in again if the previous Redis session expired.

### Recurring 422s and prompt simplification · Discussion

The developer saw both examples succeed and reported another 422 on the same category question and other prompts. Available Compose logs contained no matching rejection. The cause of this recurrence is unknown. Prompt length alone does not establish causation.

Propose keeping one generation call, shortening repeated instructions, using the existing response schema for field structure, and including glossary citation guidance only when definitions are supplied. Keep clarification, overrides and glossary proposals available even without matches. Preserve validation and named bindings. Test multiple SQL shapes and paraphrases for the same intent, including nested aggregates and zero guards. Compare repeated fresh generations under controlled conditions separately from deterministic replay, recording rejection stage and numerical correctness independently. Additional live calls need separate approval. Defer automatic correction to F018.

### Manual findings · 2026-12-23

The developer reported 17 of 20 scenarios passing as written. Q13 and Q15 returned 422. Q17 initially returned 120, then 123.42 after the desired output columns were specified. The two latest log rejections were policy-stage UNSUPPORTED_OPERATION and PARAMETER_MISMATCH. Without request IDs their association with the questions is unconfirmed.

The tested net revenue wording leaves settlement status unspecified. The reference totals count settled refunds only. Order 12 has a pending ₹100 refund. A separate exploratory request for “successful payments” used a nonexistent status. The fixture constrains payment status to captured or failed, but the discovered column metadata omits that constraint.

Initial recommendation before B2 approval — keep prompt simplification and regression coverage focused on period comparisons and ratios. Inspect rejection causes before changing validation rules. Discuss exposing finite status choices from schema metadata separately. Show a defensible mapping as an assumption and clarify ambiguous mappings using F014. No additional live calls authorized.

## B2 approved · 2026-12-24

The developer approved prompt simplification, validator review, expanded regression coverage and discovery of explicitly declared finite column values. Supply those values as untrusted schema metadata to help analysts unfamiliar with database terminology. State defensible mappings, clarify materially ambiguous mappings and keep one model call. Never sample business rows for choices. Reuse F005 discovery and F014 clarification and assumptions.

### Implementation and limits

- `PostgresSchemaDiscovery` reads catalog metadata with the same restricted reader and repeatable-read snapshot as the columns and keys. It recognizes PostgreSQL enums and the canonical representation of a validated single-column text `IN` check. It omits ambiguous, compound, oversized and unsupported declarations. The 32-label limit bounds model input. Text checks are limited to 4,096 characters and labels to 128 encoded characters. Changes appear on the next discovery. Neither row samples nor raw check expressions go to the model.
- `SqlGenerator` selects a glossary section based on whether the request matched any terms. The v8 instructions use 223 whitespace-separated words without definitions and 244 with them, excluding the generated response schema and user payload. Declared labels can add input tokens. They guide the model, so a live answer can still pick the wrong meaning. This is why mapping assumptions and the ambiguous case both need manual checks.
- Validator review found an earlier revenue attempt used `to_char` for calendar labels. Support the literal formats `YYYY`, `YYYY-MM` and `YYYY-MM-DD` with recursive argument checks. Other masks remain unsupported. No changes to access checks, user filter binding, retries or execution limits. Neither of the latest 422s could be tied to an exact query.
- Failure experiment for discovery: run `SchemaDiscoveryTest.discoversDeclaredChoicesAndRefreshesWithoutReadingBusinessRows`. A second constraint narrows the possible values. The next discovery omits the original list instead of presenting an invalid choice. The same test adds an enum label and sees it without inserting any rows.
- Interview question: Why does a successful SQL comparison against an unknown text status return no rows even when a check constraint restricts the possible stored values?

### B2 verification · 2026-12-24

The first discovery test could not start Testcontainers because Docker Desktop was stopped. After starting Docker Desktop, the following checks passed.

- In `backend/insightflow-app`, `./mvnw -o -B -ntp -Dtest=SchemaDiscoveryTest,SqlGeneratorTest test` passed 35 tests.
- In the same directory, `./mvnw -o -B -ntp spotless:apply clean verify` passed 208 tests including PostgreSQL, Redis, deterministic model responses, payment choices, Q13 replay, Q15 comparison and Q17 average. Zero failures, errors or skips.
- From the root, `git diff --check` and `docker compose build backend` passed. No UI or public API changes. The initial B2 checks were offline. Subsequent manual testing exposed the HTTP 502 regression below.

## Changes requested · 2026-12-24 · HTTP 502

Manual B2 testing repeatedly failed. The supplied request ID shows Gemini usage and INVALID_OUTPUT in the gateway before SQL validation.

### Diagnosis and fix

After v8 condensed the prompt, the model returned SQL and populated the optional field reserved for a follow-up. Two live synthetic reproductions returned SQL with a question string the same length as the input, triggering response construction errors. The supplied request ID shows INVALID_OUTPUT with 223 output tokens. The original reply was never logged, so its exact contents cannot be confirmed.

The v9 prompt distinguishes the three reply shapes and tells the model to omit question for SQL. The generator compares any returned question against the original request before binding. Only an exact echo is redundant. A different question accompanying SQL still fails closed. Existing definition citation checks, proposal verification, SQL validation, permissions and read-only execution remain in place.

For a separate opt-in check with Docker and an exported Gemini key, run `./mvnw -o -B -ntp -Dtest=AnalyticalLiveIT test` from `backend/insightflow-app` after dependencies have been cached. This uses three live requests and runs through the authenticated question API with synthetic Testcontainers data. The live test checks shape, row counts, order IDs and glossary citation. The deterministic tests verify precise monetary values.

### Live verification and separate SQL failures

The first harness run had the test model disabled and did not contact Gemini. After opt-in, 15 live requests used Gemini 3.5 Flash Lite with a 15-second timeout and the synthetic PostgreSQL 17 test database. Two v8 responses failed decoding. All 13 responses across the v9 debugging iterations decoded successfully. This measures the observed response contract only.

- The direct generation and execution checks passed for successful payments and latest five order IDs. During the authenticated API checks, latest orders passed repeatedly. Payment filtering initially failed SQL policy validation when the model used a literal status. After clarifying binding instructions, the API returned 16 payment rows.
- Monthly revenue initially failed validation with an unsupported time-zone operator, then with unbound range endpoints. The validator now checks the operand and zone of `AT TIME ZONE` and converts simple integer `BETWEEN` endpoints into ordered JDBC bindings before parsing and validation. The final targeted API run returned 12 rows and the expected definition citation. The monetary totals are checked offline. These were separate runs across revisions. No claim of live accuracy or elimination of 422s.
- Manual retest: retry the previously failed version, then ask “Give successful payments” and run Q13. Confirm the counts and compare November amounts with the manual checklist. A new request ID can be correlated with the logged gateway outcome and validation stage. No query or raw model response is needed for this check.

Final offline verification passed in `backend/insightflow-app` with `./mvnw -o -B -ntp spotless:apply clean verify` (215 tests, no failures, errors or skips). Reviewed the diff and passed `git diff --check`. Ran `docker compose build backend` and `docker compose up -d --no-deps --wait backend`. All five services were healthy after the refresh.
