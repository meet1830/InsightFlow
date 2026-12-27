# F017 Investigation lifecycle

**Done · 2026-12-24 · M3 Investigate and revise · R1, R4**

First M3 feature. M2 is merged. Builds on [F013 private history](F013-private-history.md), [F016 evidence](F016-charts-and-evidence.md), [F006 model calls](F006-model-integration.md) and [F009 execution](F009-bounded-execution.md). Developer approved the proposal on 2026-12-24. Reusing saved versions preserves ownership and avoids automatic replay of paid work.

## Goal and scope

An analyst can submit “Latest five orders”, leave the page, reopen the same version and see its current stage or saved answer. They can stop work explicitly and retry after interruption without losing the original attempt.

Keep the existing single-question analysis, including definitions, clarifications and glossary decisions. Defer SQL repair to F018, adaptive checks to F019, synthesis to F020 and conversational replies to F021. Exclude distributed scheduling and automatic replay.

## Approved design

1. **One run per submitted version.** F013 committed an UNCONFIRMED history row before synchronous analysis. Add lifecycle fields to that version in application PostgreSQL. Keep execution state separate from answer type so a clarification can complete successfully. Preserve legacy snapshots and unconfirmed attempts. Reject stale edits and concurrent submissions on an active conversation with 409.
2. **Submit and observe.** Keep both question POST bodies. Return 202 with conversation ID, version and status after saving and scheduling. Update Workspace alongside the API. Read status and final evidence through the existing version GET. Add GET /api/v1/questions/{id}/versions/{version}/events for SSE and a CSRF-protected POST at the sibling /cancel path. Save each stage before publishing it. Send the current snapshot on connection, then increasing revisions with safe stage names such as generating, validating and executing. Ignore stale events. On reconnect or terminal notification, refresh the version. Never resubmit on disconnect. Keep SQL, rows, prompts and reasoning out of progress events.
3. **Bound work.** Start with one application instance, two workers and four waiting slots. The analytics pool has four connections. Two workers leave room for other callers. Use a 90-second deadline from submission including queue time, one model call and at most one validated execution. Preserve the 15-second model transport limit, 30-second SQL limit and 10,000-row cap. Enforce remaining time across stages and expire queued work. These configurable defaults are unmeasured. F018 and F019 must budget additional attempts explicitly. On saturation retain a failed version, return 503 with its identifiers and offer Retry. Never run overflow work on the HTTP thread.
4. **Keep work private.** Check active analyst ownership on reads, stream subscription and cancellation. Return the same 404 for foreign and unknown versions. Recheck session access during streaming and close on expiry. Bind workers to the persisted membership and recheck active analyst rights before external work and saving evidence. Stop work on revocation. A closed tab or expired browser session alone leaves the private run intact.
5. **Resolve races in PostgreSQL.** Move queued → running → completed or failed. Cancel an unstarted task directly. For running work persist cancelling, signal the worker, abort active model transport and JDBC statements, then mark cancelled after cleanup. Cancel the individual HTTP call in the Gemini adapter. Discard late results. Use conditional updates so only one terminal outcome wins and save completed evidence atomically. Repeated cancellation returns current state. Apply the same cleanup on deadline expiry with a distinct timeout message.
6. **Recover visibly.** Before accepting work on startup, mark unfinished runs interrupted and offer explicit Retry as a new version. Never resume a cancelled request automatically. Keep previous answers unchanged.

## Trade-offs and decisions

- **Recovery.** Use explicit Retry. Automatic replay can repeat paid calls and use changed data. A durable job queue with leases would support multiple instances but adds coordination beyond the initial deployment.
- **Progress.** Use a current snapshot over SSE. A complete event log allows replay of every missed transition but adds storage and ordering work. Reconnecting analysts need the current stage and preserved evidence.
- **Capacity.** Use the limits above and a saved overload failure. Rejecting before persistence saves writes but loses the submitted question. Record queue saturation, stage timings, model usage and outcomes without private payloads.

## Observable acceptance checks

- With a delayed deterministic model, submit a question and observe 202 before release. Disconnect during generation, reopen and confirm one call and one saved answer. Check Retry, Edit, clarification, definition, chart and legacy history views.
- Attempt direct reads, streaming and cancellation as another analyst, admin-only user and anonymous caller. Verify no private data or state change. Revoke access mid-run and check the stream closes and no new evidence appears.
- Cancel queued, blocked model and running PostgreSQL work separately. Verify no queued call starts, the stub observes transport closure, the query stops, capacity returns and the next request succeeds. Race completion against repeated cancellation and check one immutable outcome.
- Hold two workers, fill four slots in separate conversations and submit a seventh. Check the saved overload failure and zero external calls for that version. Shorten the deadline and verify expired work cannot start or publish a result.
- Restart during a delayed run. Reopen the interrupted version, verify no automatic calls, then retry once and confirm the original remains accessible. Cover API and React behavior with offline fixtures and real PostgreSQL.

## Implementation walkthrough

1. Flyway V10 adds nullable lifecycle fields and a revision to `answer_history`. Legacy rows retain null state. `QuestionService` commits the version under the membership lock before dispatch. This also lets another tab reopen it immediately. Only one active version is allowed per conversation.
2. `Investigations` schedules the work on a bounded executor. The worker uses a separate Spring Security context with the submitting authentication. Existing services resolve current roles in PostgreSQL. A one-second membership check also stops outstanding work after removal. The deadline includes queue time. Configure `investigation.workers`, `investigation.queue` and `investigation.timeout` (defaults 2, 4 and 90s). Stage durations and outcomes are logged without question text.
3. `Cancellation` uses Java 25 ScopedValue to associate an abort callback with the worker. OkHttp tracks the individual Gemini call through body consumption. The SDK skips default timeouts for custom clients, so the adapter sets them explicitly. Catalog reads, PostgreSQL description and execution register their statements. After a stop request, the worker releases resources before recording the final outcome. Completion requires a still-running version and an active owner in the same update that writes the evidence.
4. `ProgressStream` sends the saved snapshot and checks Redis session validity, membership and the version every 500 ms. Only increasing revisions carry data. A heartbeat helps detect closed connections. The React client closes the stream on navigation and reads the version again after a terminal event or stream error. Fast stages may be skipped between snapshots. Each connected tab adds database and Redis reads. Revisit this cost with F025 load measurements.

### API example

Use the same authenticated browser session throughout. Supply the current CSRF token in `X-CSRF-TOKEN` on POST. Paths below are relative to `/api/v1/questions`.

| Request | Expected result |
| --- | --- |
| POST to the collection with `{"question":"Latest five orders"}` | 202 with `id`, `version`, `type: UNCONFIRMED` and queued progress. The saved version may already have advanced. |
| GET `/{id}/versions/1/events` | SSE data such as `{"state":"RUNNING","stage":"GENERATING","revision":1}`. Reopening sends the current snapshot. |
| GET `/{id}?version=1` | Current progress and, after completion, the original result or safe failure. |
| POST `/{id}/versions/1/cancel` | 200 with the current version. A completed answer stays completed. |
| POST `/{id}/versions` with `{"expectedVersion":1}` | 202 for a fresh version or 409 if stale or active. Include `question` to edit. |

A failed run has `type: FAILED` and a safe detail. Progress distinguishes failure, timeout, cancellation and interruption. An admission failure returns 503 with `conversationId` and `version` when the attempt was saved.

## Manual checklist

- [ ] Follow the [demo setup](../DEVELOPMENT.md#run-the-demo) with a local Gemini key in the ignored root `.env`. Run `docker compose up --build`, open http://localhost:8081 and sign in as a demo analyst. Use synthetic data only. Live requests consume quota.
- [ ] Ask “Show the latest five order IDs ordered by placement time and then ID, both descending.” In browser Network tools check the 202, events and version GET. Refresh while pending. Expect one submission and IDs 14, 13, 15, 12, 11 on the original fixtures. Check saved SQL and reopen a pre-upgrade answer if available.
- [ ] Retry and choose **Cancel investigation** while active. Expect a cancelled version with no rows and an unchanged prior version. A completion that won the race keeps its answer. Retry again and verify a new version can succeed.
- [ ] Open the same URL in another analyst profile. Expect no access. Check the events URL and attempt cancellation with that profile’s CSRF token. Both should return 404.
- [ ] For a restart experiment, interrupt a pending request with `docker compose kill -s SIGKILL backend` on the disposable demo stack, then `docker compose start backend`. Reopen after startup. Expect interruption with no automatic replay. Choose Retry and verify both versions remain accessible.
- [ ] For deterministic overload and cancellation experiments without live calls, run `./mvnw -o -B -ntp -Dtest=QuestionApiTest,InvestigationsTest,GeminiGatewayTest,QueryExecutorTest test` in `backend/insightflow-app` with Docker and cached dependencies. Expect the seventh submission to be retained as a failure and both worker and reader capacity to recover.

**Interview question.** Why does cancellation need both an abort callback and a conditional database update? Aborting releases scarce capacity. A late provider response can still race with cancellation, so the database must also reject any attempt to overwrite the winning outcome.

**Limits.** Use one backend instance. Multiple instances would need leases to identify abandoned work. Cancellation closes the local HTTP transport but cannot guarantee that the provider stops billing. Resource cleanup can finish after the deadline. A database outage that prevents a terminal write can leave a version pending until restart recovery.

## Verification · 2026-12-24

- In `backend/insightflow-app`, final `./mvnw -o -B -ntp clean verify` passed 228 tests with zero failures, errors or skips, including PostgreSQL and Redis Testcontainers, architecture checks and the local HTTP stream. Spotless passed and JaCoCo generated its report. Reviewed the diff and ran `git diff --check` successfully.
- The initial custom HTTP client lost the SDK timeout. The delayed fixture caught it. After setting the client deadline, tests confirmed timeout, closure observed by a streaming local stub on cancellation and a successful subsequent call. A separate PostgreSQL test cancelled a reader while an exclusive lock was still held and reused its single connection.
- The first full build passed its tests but failed Spotless after a new HTTP test was added during verification. After formatting, that test exposed a second Redis session save during async completion. Spring Session now filters initial requests and errors. The real HTTP test verifies that removing the Redis session cleanly closes SSE while the owner can still cancel from a different session.
- In `frontend`, `npm run verify` passed type checking, lint, formatting, 41 tests and the production build. Earlier runs caught a lint issue and stale reconnect text when React batched the read. The refreshed version now remounts its stream. Vite warned about the 526.84 kB chart chunk.
- Live Gemini evaluation, a full Compose crash and the developer's browser walkthrough remain unverified. Automated restart coverage starts the lifecycle service over persisted unfinished PostgreSQL rows. The model and browser streaming fixtures are deterministic.

## Acceptance · 2026-12-24

The developer accepted F017 and will push and merge the local commit. No individual manual test results were reported. Keep the single-instance recovery constraint and measure stream overhead in F025. F018 SQL correction is next after merge.
