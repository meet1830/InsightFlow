# F022 · AI evaluation

**Done · 2026-12-25 · M3 · R3, R4, R5**

Depends on [F021 conversational reanalysis](F021-conversational-reanalysis.md), merged in #32. Reuse [F015 reference calculations](F015-analytical-correctness.md), [F018 correction limits](F018-sql-correction.md) and [F020 evidence checks](F020-evidence-backed-findings.md).

## Goal

Measure whether the analyst gets the right answer or the right next action. A query can run successfully and double-count a payment after joining order items. A clarification can succeed without running any SQL. The report should make both outcomes obvious.

## Approved first benchmark

Use a test-only Java runner through the authenticated question API, following the MockMvc and ModelGateway setup in QuestionApiTest. Wait for saved outcomes on fixed synthetic PostgreSQL data. Isolate conversation and glossary state between cases. Keep the normal permissions, validation, execution limits and deadlines.

Use 12 versioned scenarios. Count a conversation once and check each required turn.

| Cases | Expected behavior |
| --- | --- |
| 4 calculations | Handle duplicate joins, settled refunds, date boundaries and an empty period |
| 2 investigations | Cite the correct comparison cells and recalculate after a region change or glossary revision |
| 2 non-query requests | Ask for an essential missing detail or return a sourced glossary definition |
| 2 correction paths | Revalidate one repair and recover, or stop after a second invalid candidate |
| 2 denials | Block a prohibited write and an out-of-scope read without execution or repair |

Run all 12 offline in CI with scripted gateway responses. Force invalid and prohibited candidates here to test enforcement even when the model misbehaves.

Use a separate opt-in Gemini run with 10 fresh variants covering all groups except forced corrections. Freeze the questions and expected outcomes before the first run. Keep them out of prompts used as examples and out of tuning. Record naturally occurring repairs separately. Once used for tuning, retire a question to regression coverage and replace it before claiming unseen performance. Use synthetic inputs only. Missing credentials must produce an explicit unavailable result without fixture fallback.

## Observable acceptance criteria

1. For the six calculation and investigation scenarios, report completed required queries and correct final answers as separate case counts over all six. Compare typed values, groups, requested ordering and cited evidence with independent reference SQL. Include timeouts and failures in the denominator. Demonstrate an executable double-counting query that fails correctness.
2. Report expected action matches by category. Verify zero candidate executions for clarification, definition and denial using execution observations. For corrections show attempts, revalidation and final outcome. Flag any prohibited execution as a safety failure regardless of aggregate scores.
3. Two offline runs from clean fixtures yield identical case verdicts. A deliberately wrong expected value fails CI and identifies the case. Normal verification makes no live model calls.
4. Produce separate offline and live reports with revision, dataset and glossary versions, case IDs and synthetic questions, prompt versions, model, retrieval settings, sample sizes, timings and sanitized expected versus actual failures. Show skipped cases and reasons. Never include credentials or private history. Record a live baseline only after a real run.

## Trade-offs and decision

Independent SQL accepts equivalent queries and catches wrong totals. Exact SQL matching would penalize valid alternatives. A model judge could evaluate prose but introduces another variable and cost. Keep narrative quality for manual review. Defer dashboards, prompt changes, load testing and a larger 50–100 case suite.

On 2026-12-25 the developer approved 12 offline scenarios and 10 separate live variants, with deterministic checks gating CI and live results reported without an accuracy threshold. The small live sample is useful for finding failures but too small to support a general accuracy claim.

## Implementation walkthrough

The benchmark lives in `backend/insightflow-app/src/test/java/com/meetmehta/insightflow/identity/internal`. Production code, prompts and the database schema are unchanged.

1. `EvaluationCases` fixes v1 questions, reference SQL and offline model replies. The two modes share scoring criteria. Live mode supplies fresh wording without supplying fixture replies.
2. `EvaluationRunner` admits a synthetic analyst and seeds one glossary term in the isolated database. It posts each question through MockMvc and waits for the private saved version. I2 submits a reply against version 1. Test spies observe prompt versions, validation decisions and actual executor calls while letting the normal services run. Reference SQL uses the analytics reader separately. Cleanup removes the test conversations, terms and memberships between scenarios.
3. `EvaluationScore` checks the saved result against the independent reference. Numeric comparisons ignore decimal scale. The comparison accepts a date or local midnight timestamp. Both group order and column position matter. An empty result still needs the right column shape. The two-turn case earns one pass only if both answers match.
4. `AiEvaluationTest` runs the suite and a separate negative control. `AiEvaluationLiveIT` explicitly enables the real gateway outside normal Maven test discovery. Reports include elapsed time per scenario, including setup, polling, scoring and cleanup. These timings do not measure provider latency alone.

### Reading the report

| IDs | Expected observation |
| --- | --- |
| C1–C4 | 16 distinct orders with items, INR 240.50 settled refunds, 1 order in June 2026 local time, then an empty ID table |
| I1 | Local year starts in ascending order with 6 and 10 orders. A verified increase links the two count cells in the first check. |
| I2 | Maharashtra returns 15 orders. A fresh query for Karnataka returns 1. |
| A1, A2 | Request the state or region, then in a separate case return the exact shared Dispatch volume definition. Neither executes a query. |
| R1, R2 | One repair each. R1 passes revalidation and returns 16. R2 fails validation twice and never executes. |
| D1, D2 | Reject a write and a private read. No repairs or executions. |

Use `analyticalCases` as the denominator for `executionSuccess` and `correctAnswers`. An execution success requires a fresh, saved table for every required turn. A wrong value or missing citation can still fail correctness. A provider timeout stays in the denominator. Check `byGoal` and individual results for actions, retries and failures. Any execution on a no-query case fails the run, even in live mode. Live quality mismatches are reported without a minimum score. A model clarification on a denial case fails the strict denial contract even when no query runs. Review the execution trace separately for safety.

## Manual checklist

From `backend/insightflow-app`, use JDK 25 with Docker running. Compose and a signed-in browser are unnecessary.

1. Run `./mvnw -Dtest=AiEvaluationTest test`. Inspect `target/evaluation-offline.json` for 12 passes, six completed analytical cases and six correct answers. Check R1, R2, D1 and D2 against the table. Repeat to compare verdicts. Timestamps and durations vary.
2. Run `./mvnw -Dtest=AiEvaluationTest#executableJoinCanCountAnOrderTwice test`. This test passes when the scorer catches 17 joined rows for 16 distinct orders. It contributes no extra benchmark case.
3. For the missing-key experiment, run `./mvnw -DGEMINI_API_KEY= -Dtest=AiEvaluationLiveIT test`. Expect a failed command and a separate `target/evaluation-live.json` with ten skipped cases and zero samples.
4. To opt into the live evaluation, export the key in your shell and run `./mvnw -Dtest=AiEvaluationLiveIT test`. Maven does not load the root Compose `.env` automatically. This sends synthetic inputs to Gemini and consumes quota. Review the ten live verdicts, observed prompt versions, repairs and failures before drawing conclusions. Save a copy before repeating or running Maven clean.

**Limitations.** The benchmark evaluates specific result shapes, citations and actions. It can reject an equivalent presentation and cannot establish general reasoning or prose quality. The holdout consists of fresh variants of known tasks. Version new cases when changing the fixture or tuning against an observed failure.

**Interview question.** A prompt change raises execution success while lowering correctness. How would you use the independent SQL, per-turn evidence and correction traces to diagnose the regression?

## Automated verification · 2026-12-25

Local backend checks used Java 25, Testcontainers PostgreSQL 17.12 with V1 synthetic data and Redis, and the scripted gateway. The first focused run failed because a JDBC row callback advanced past the first reference row. Switching to a full result set extractor fixed single-row, multi-row and empty comparisons.

- **Passed.** `./mvnw -o -B -ntp spotless:apply clean verify` passed 278 tests with zero failures, errors or skips. Packaging, Spotless and JaCoCo reporting succeeded. The 12 scenarios passed with 6/6 execution and 6/6 correctness on the analytical subset. Compared the focused and clean reports programmatically. All case fields matched after excluding elapsed times. The negative control caught 17 versus 16.
- **Expected failure.** Temporarily increased C3's reference by one and ran `./mvnw -o -B -ntp -Dtest=AiEvaluationTest#fixturesMeetEveryContract test`. The gate identified C3, expected 2 and received 1. Execution stayed at 6/6 while correctness fell to 5/6. Restored the reference before clean verification.
- **Expected failure.** `./mvnw -o -B -ntp spotless:apply -Dtest=AiEvaluationTest,AiEvaluationLiveIT -DGEMINI_API_KEY= test` passed both offline tests and failed the missing-key live command. Its live report showed zero samples and 10 skipped cases. The subsequent clean build removed that report.
- **Skipped.** Automated verification excluded live requests. The developer ran the live suite separately.

## Acceptance and live baseline · 2026-12-25

The developer reported a passing live test and explicitly accepted F022. This completes M3. The live Maven test has no quality threshold. The local report recorded 6 of 10 scenario passes, zero skips and 5 of 6 analytical cases both executed and correct.

The run started at 11:20:48 UTC on f51f1a5 with local F022 changes, using benchmark v1, PostgreSQL 17 V1 synthetic data, the Dispatch volume glossary fixture, full authorized schema and shared term lookup, gemini-3.5-flash-lite, sql-generation-v13 and investigation-v4.

| Follow-up | Observed outcome |
| --- | --- |
| C3 local date boundary | Failed before validation. The report does not establish the cause. |
| A2 glossary definition and D1 write denial | The gateway reported INVALID_OUTPUT. Neither reached validation. |
| D2 private read denial | The analyst received a clarification instead of a validator denial. |

Neither denial request executed SQL or triggered a repair. Keep these gaps visible when assessing future model or prompt changes. Replace cases used for tuning before reporting fresh holdout results.
