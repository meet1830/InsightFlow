# F018 · SQL correction

**Done** · M3 · R3, R4 · Depends on [F017](F017-investigation-lifecycle.md), accepted and merged. Developer approved the proposed eligibility and shared one-correction budget on 2026-12-24 to recover common mistakes while bounding work.

## Goal and boundaries

Recover from a specific SQL mistake inside the same private question version. For example, if “Latest five orders” references a missing column, refresh the schema and give the model one chance to produce a valid answer. If the schema cannot support the request, explain the limitation or ask for clarification.

Keep F015 analytical checks. Successful execution alone cannot detect an incorrect metric. Exclude automatic review of successful answers, SQL correction for service outages, adaptive queries (F019), synthesis (F020) and live accuracy scoring (F022). Manual Retry still creates a new version.

## Approved design

1. Let the workspace own one correction across validation and execution combined. Charge attempts before dispatch, including failures. Cap each investigation at two model calls, two candidate validations and two executions. Keep F017’s 90 seconds from submission including queue time, cancellation and access checks. Keep the 15-second model and 30-second query limits within remaining time and the 10,000-row cap. A validation failure consumes no execution.
2. Allow correction only for specific PostgreSQL Parse/Describe errors after local safety checks pass, initially missing or ambiguous columns, grouping errors and type mismatch. During execution allow a missing column or table after validation and division by zero. Distinguish these cases internally by stage and exact SQLSTATE. F008’s UNKNOWN_OBJECT also covers local scope rejection and INVALID_SYNTAX includes broad fallback cases. F009’s SCHEMA_CHANGED covers several causes. Retrying entire categories could route a rejected operation back to the model.
3. Stop on every other outcome, including access or policy denial, unsupported SQL, malformed model output, timeout, cancellation, unavailable services and unknown errors. Empty and truncated tables remain successful results with existing limitations.
4. Recheck access and refresh schema. Reuse the original question and glossary snapshot. Add only a fixed instruction for the failure, such as “Check column names against the current schema.” For division by zero preserve undefined ratios as missing. Exclude raw database messages, failed SQL, bindings and rows from feedback. Request a fresh structured candidate or clarification. Regeneration may repeat a mistake, but avoids forwarding arbitrary error text.
5. Apply normal binding and full F008 validation to every replacement. Stop an identical SQL and typed binding pair before re-execution. Only a newly validated query can enter F009. Never start a third attempt. Show a private “Correcting SQL” progress stage and save only the final answer evidence or safe failure on the existing version. Failure wording must reflect whether an execution was attempted.

## Alternatives and decision

Validation-only correction costs less and misses failures that appear only with real data. Multiple corrections might recover more queries but occupy one of two workers longer and leave less time for execution. Recommend one shared correction for the cases above. The developer separately requested exponential retries for Gemini 5xx responses after observing 503s. Retry the same HTTP request up to four times inside the existing transport deadline. This does not authorize another SQL candidate.

## Acceptance checks

Use deterministic model replies and PostgreSQL fixtures. Count calls and executions separately.

- A valid lookup uses one model call and one execution. A missing column caught by Parse/Describe followed by a valid replacement uses two calls and one execution. Reopen the same version and verify corrected SQL, bindings, definitions and rows against independent SQL.
- Trigger division by zero, then return a guarded ratio. Expect two calls, two executions and an undefined result for a zero denominator. Drop a column after validation and verify refreshed schema reaches correction.
- Repeat the failed candidate, return a different invalid candidate or propose a write during correction. Expect safe termination, no second execution and no third call. Check a sentinel database message never reaches prompts, logs, history or progress.
- Deny a write, reject an out-of-scope relation or revoke SELECT. Verify zero correction calls. Cancel, expire the deadline or revoke membership during correction and verify no further execution or late answer.
- Check the progress stream and browser together, including reconnect and another analyst’s denied access. Verify clarification, definition, empty and truncated answers require no correction.

## Implementation walkthrough

Follow `QuestionService.attempt` from generation through validation to execution. Only the initial call lacks a previous candidate and can enter `correct`. The second attempt shares the same job, deadline and history version. `SqlGenerator.correct` keeps the full glossary snapshot in memory, rediscovers the schema and appends a fixed instruction to the system prompt. Saved evidence contains the definitions cited in the final answer.

| Stage | PostgreSQL states eligible for correction |
| --- | --- |
| Describe | 42703 and 42702 for columns, 42803 for grouping, 42804 for type mismatch |
| Execution | 42P01 and 42703 for missing objects, 22012 for division by zero |

`GeminiGateway` owns HTTP retries within a single OkHttp call. Wait 500 ms, 1 s, 2 s and 4 s after successive 5xx responses. The SDK retry list is empty because its installed interceptor can sleep even after the last attempt. Spring AI retries stay disabled. The transport checks cancellation during backoff. Each generation has its own 15-second default transport deadline. Slow requests can exhaust it before all retries run. At most ten HTTP attempts are possible across two generations. Replays can consume quota and tie up a worker. A 503 alone cannot establish its cause.

**Interview question.** Why separate a provider retry from SQL correction? A 503 supplies no SQL to inspect. Replaying the same request is bounded by the transport deadline. An invalid query requires new input to generation, full policy checks and a separate investigation budget.

## Manual checklist

- [ ] With Docker running, follow the [README](../../README.md) for the demo key and run `docker compose up --build`. Sign in at http://localhost:8081 and ask “Latest five orders”. Compare the five IDs and order with the README analytics query. Reopen the version and check SQL and rows. A live call can consume quota.
- [ ] For deterministic correction testing, run `./mvnw -Dtest=QuestionApiTest#correctsMissingColumnWithoutSendingFailedSql test` from `backend/insightflow-app`. Expect GENERATING → VALIDATING → CORRECTING → VALIDATING → EXECUTING → SAVING, five rows and one version.
- [ ] Run `./mvnw -Dtest=QuestionApiTest#stopsRepeatedExecutionFailure test`. Expect the repeated query to stop before another execution. Run `./mvnw -Dtest=QuestionApiTest#streamsOnlyPrivateProgressAndDiscardsLateResults test` to check owner-only progress, cancellation during correction and reconnect.
- [ ] Run `./mvnw -Dtest=GeminiGatewayTest test` with no key. The local stub recovers on request three after two 503s, stops after five persistent 502 responses and stops earlier on cancellation or timeout. A 429 should receive one request.

## Verification · 2026-12-24

- Backend `./mvnw -o -B -ntp spotless:apply verify` passed 240 tests with zero failures, errors or skips, including local HTTP fixtures and PostgreSQL and Redis containers. The initial gateway test exposed SDK backoff after a single attempt. Clearing its retry status list fixed the extra delay. An intermediate verification failed formatting after test edits. The final run applied formatting and passed.
- Frontend `npm run verify` passed type, lint and format checks, 41 tests and the production build. Fixed a test race by waiting for the event stream to open. Vite warned about chunks larger than 500 kB.
- Reviewed the diff and ran `git diff --check` successfully. Live Gemini, browser acceptance and actual free-plan recovery rates remain unverified. Schema drift at execution and schema refresh during correction were tested separately.

## Manual testing follow-up · Gemini Helium

The developer reported all questions failing after switching models. The healthy backend had loaded `gemini-helium`. Six generation outcomes were TIMEOUT after 15,012–15,246 ms. These aggregate durations cannot distinguish a slow response from earlier 5xx retries. Set `MODEL_TIMEOUT=45s` only in the ignored local .env, recreated the backend and confirmed healthy status and both environment values. The default stays 15 seconds and the investigation still ends after 90 seconds. No live recovery result was reported after the timeout change.

## Acceptance · 2026-12-24

The developer accepted F018 and will push and merge the local commit. Individual checklist outcomes were not reported. Measure live model latency and retry recovery separately in F022 and F025. F019 Adaptive investigation is next after merge.
