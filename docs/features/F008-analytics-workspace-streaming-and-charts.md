# F008 Analytics workspace, streaming and charts

**Done · 2026-12-18** · [Requirements](../REQUIREMENTS.md#f008f011--workspace-retrieval-and-conversation)

An analyst can ask one standalone question, watch progress, stop work, inspect a verifiable answer and recover it after refresh.

## Dependencies and scope

Reuse [F002](F002-authentication-authorization.md) sessions, CSRF and issuer/subject ownership. Replace the sample conversation map with real history. Use the F003 reference data, F004 approved schema, F005 gateway, [F006](F006-structured-query-planning.md) planner and [F007](F007-query-validation-and-read-only-execution.md) execution boundary. Keep SQL generation and data scope in analytics.

One new conversation per standalone submission. A clarification invites a revised complete question. Defer retrieval to F009–F010, multi-turn persistence and context to F011, feedback to F012, overall deadlines to F015 and exports to F018. No new metrics or model-generated chart code.

## Approved data access · 2026-12-18

The developer approved Spring Data JPA for application entities such as conversations and analyses, and Spring JDBC for analytics execution and result batches. JPA manages entity relationships and lifecycle. JDBC keeps F007 query execution explicit and avoids tracking every result row in the persistence context. Batch writes use application credentials. The analytics connection stays read-only.

## Approved streaming and cancellation · 2026-12-18

The developer approved REST + SSE with independent asynchronous execution and explicit cancellation. Disconnecting leaves execution running. Persisted status lets the browser recover without submitting the question again. Use Spring MVC with `SseEmitter` under `/api/v1` and a bounded background executor. Carry the authenticated identity into the worker and retain service-level authorization. A single streaming POST saves a request but complicates refresh and reconnection. WebSockets add a bidirectional protocol for one cancel command.

- CSRF-protected `POST /analyses` accepts a question and returns 202 with analysis and conversation IDs. Validate input and access before dispatch. Use existing conversation list/detail routes for history.
- `GET /analyses/{id}/events` uses same-origin EventSource. Send both IDs and increasing sequence numbers. Report real stages, including planning and validation/execution, then provisional batch counts and a bounded preview. Keep browser writes off the JDBC callback. A slow tab can miss previews without losing saved results.
- On initial subscribe or reconnect send the current snapshot, including any terminal outcome. Ignore duplicate or older events. On stream loss reconcile via `GET /analyses/{id}` and reconnect while active. Closing a tab leaves work running. Close EventSource at terminal status. Disable proxy buffering and test through Nginx.
- CSRF-protected `POST /analyses/{id}/cancel` atomically records cancellation if still active. Signal F007's statement callback, including cancellation racing callback registration. During planning discard late model output and skip execution. A provider call may still finish. Repeated cancellation returns the recorded state.
- A row lock and an active-state check allow one terminal state to win. Success and empty require an F007 Answer. Clarification, unsupported, denied, timeout, cancelled and failed clear previews and show safe details. Preserve applied values where permitted. Never infer success from stream closure. Use Problem Details for HTTP errors before streaming.

## Approved database layout · 2026-12-18

The developer approved two logical PostgreSQL databases on one local server with separate credentials and Flyway migrations.

- The application database holds `conversations`, `analyses` and `analysis_result_batches`. InsightFlow owns history, lifecycle and result writes.
- The existing `analytics` database holds orders, products and other source tables. The analytics module reads it with restricted credentials. F031 moves this access into the Analytics Service while history stays with the application. No third InsightFlow database is needed.

## Approved frontend stack · 2026-12-18

The developer approved Apache ECharts for interactive charts, TanStack Query for server state, native EventSource for SSE and React local state for the draft, selected view and transient progress. This keeps saved answers in one client cache and lets the browser handle stream reconnection. A custom SVG saves bundle weight but requires maintaining axes, labels and interaction. Using React alone for server data requires custom cache invalidation and refresh coordination.

## Approved scope · 2026-12-18

The developer explicitly approved the complete design and requested implementation. Approved → In development. Standalone snapshots make refresh reproducible without repeating model calls, while multi-turn context stays in F011.

### 1. What survives refresh?

Save owner, question, IDs, status, timestamps, applied values, safe outcome metadata and ordered result batches. Use short writes and page saved rows. Publish successful results only after the final status commits. Purge provisional batches on failure or cancellation. Mark interrupted runs failed on single-instance restart and clean up their batches. Separate application and analytics health indicators per R6.

This adds migrations and storage for potentially sensitive results. Restrict reads to the current analyst owner and recheck effective scope before serving saved data. Hide results if access no longer covers the original scope. Keep results out of browser storage and logs. In-memory history is simpler but loses answers on restart. Saving only questions requires another model call and can change the answer.

### 2. How should answers appear?

Provide a history sidebar, question composer with Stop, stage indicator and one answer with Chart, Table, SQL and Sources views. Use TanStack Query for history, status and result pages, with EventSource for live updates. Clear cached user data on sign-out.

Use modular Apache ECharts for monthly INR lines and ranked category percentage bars. Map typed data to fixed options. Respect table suggestions and fall back to a paged accessible table for unsuitable or oversized charts without truncating the query. Leave missing months as gaps. Show a deterministic summary from confirmed values, actual date bounds, scope and defaults, units, permitted parameterized SQL, metric definition and schema version. Exclude prompts, private reasoning and raw provider or database errors.

## Acceptance criteria

1. With deterministic planning and the F003 fixture, request Maharashtra monthly net revenue for June–November 2026. With two rows per batch verify three provisional updates and a confirmed line and table of ₹600, ₹500, ₹300, ₹200, ₹300 and ₹240.50. Verify top-five category return rates against F007 ordering and percentages.
2. Verify Karnataka June 2026 displays ₹0 and July displays empty. Omit the period and verify clarification with applied defaults and no SQL execution. Check denied, unsupported and unavailable cases.
3. Cancel during planning and after the first batch. Force timeout and failure after a preview. Verify no partial answer survives refresh, the connection is reusable and a late completion cannot overwrite cancellation.
4. Exercise late subscription, duplicate events, disconnect, refresh during execution, restart and saved answer recovery without rerunning. Confirm visible progress through the Compose proxy with a delayed fixture.
5. Test unauthenticated, non-analyst, missing CSRF, changed scope and foreign IDs across history, detail, rows, stream and cancellation. Verify logout clears the workspace.
6. Cover producer and consumer with Java service and HTTP tests, PostgreSQL integration tests, frontend component tests and a browser journey. Run affected builds and quality checks. Keep live Gemini separate.

## Implementation walkthrough

1. `ConversationService` scopes history by the authenticated OIDC issuer and subject. `AnalysisService` enforces the analyst role and rechecks F007’s `AnalysisScope` for each saved answer. A foreign ID yields 404. A standalone analysis shares its conversation’s numeric ID, serialized as a string. F011 will need a separate analysis key for multiple turns.
2. `AnalysisStore.create` commits the question and queued record before dispatch. `AnalysisWorker` carries Spring Security context into a three-thread executor with 24 waiting slots. Saturation produces a saved failure. The question limit is 4,000 characters. The worker invokes the existing planner and executor. The only confirmation of a result is an Answer matching the stored row count.
3. Each F007 callback writes ordered rows with Spring JDBC in a short application transaction. A pessimistic write lock on the JPA analysis serializes progress, cancellation and completion. The committed snapshot carries a sequence number, row count and up to three preview rows. Cancellation purges provisional data and signals the current statement, including when registration races with Stop.
4. `AnalysisEvents` registers the subscriber before reading the latest snapshot. A virtual thread sends events from a bounded queue per connection, so slow networks can miss previews without delaying a database cursor. The stream sends a heartbeat every 15 seconds. EventSource reconnects and the client reconciles with REST on errors and every 10 seconds while active. Queue capacity 16 and stream timeout 120 seconds are implementation defaults.
5. `GET /api/v1/analyses/{id}/rows?offset=0` returns up to 100 ordered rows after completion. The table pages through the entire result. Chart rendering is limited to a compatible single page. Missing months break the line. An empty result still exposes authorized SQL and sources. The query cache lives inside the signed-in workspace. Logout leaves the page and browser history restoration triggers a session reload.
6. R6 is addressed through the application database Actuator check and an independent on-demand analytics connection check in Administration. Reader outages leave sign-in available. Flyway and JPA require the application database at startup.

## Manual acceptance

Follow [Run the demo](../../README.md#run-the-demo) using a seeded volume. The live Compose override requires a Gemini key and uses quota. The [automated browser journey](../../README.md#workspace-checks) runs without a key in a separate disposable stack. Do not reseed an existing dataset to upgrade.

1. Sign in as Alice. Submit “What was monthly net revenue in Maharashtra for the last six completed months?” Verify the six INR amounts in criterion 1. Check the resolved dates, metric, state, SQL placeholders and source definition. Refresh and reopen the answer through History. No new question should appear.
2. Submit “Which five categories had the highest return rate in Maharashtra for the last six completed months?” Refresh during planning. Expect Electronics 100%, Apparel 66.67%, Footwear 50%, Home 25% and Beauty 20% in that order. Confirm both bar chart and table.
3. Ask “What was monthly net revenue in Karnataka in June 2026?” Repeat with July 2026. Expect zero for June and an empty state for July. Ask for monthly net revenue without a period. Expect a clarification and no result rows. Rephrase as a complete standalone question.
4. Start another analysis, click Stop during planning and reload. Expect CANCELLED and no chart or partial rows. If completion already won, the completed result should remain unchanged.
5. Copy an Alice workspace link, sign out fully, then open it as Bob. Expect “Conversation not found.” Check that Admin sees source status and cannot run analyses.
6. Failure experiment — run `docker compose up -d --wait backend` without the live override, sign in again and submit the first question. Expect an unavailable-model message and no rows. Earlier completed answers remain available. Restore live mode using the README command.

## Learning handoff

The main trade-off is extra database writes while the source cursor is open. They buy durable, paged recovery without holding the whole answer in heap or rerunning the query. A slow application database can still delay the source cursor. A slow browser cannot.

Interview question — if Stop races with the final batch and the browser disconnects, which operation decides the outcome? Explain how the row lock, committed state, cancellation callback and monotonic snapshot sequence work together.

## Limitations

- Single application instance. Startup fails interrupted analyses and removes provisional data. A running provider request may finish after Stop, but its late result cannot advance the analysis. Overall deadlines and rate limits remain in F015.
- History stores questions and returned data and currently lists all of the owner’s questions. No retention policy or multi-turn context is implemented.
- Live model behavior varies. The deterministic smoke build recognizes the two example questions and is excluded from normal application builds.
- The lazy ECharts chunk exceeds Vite’s default 500 kB advisory threshold. The frontend build succeeds.

## Automated verification · 2026-12-18

- Passed `./mvnw -o -ntp -B spotless:apply verify` from the backend module with JDK 25 and cached dependencies. 68 tests passed, including ArchUnit and 8 workspace tests. H2 is test-only. The build also passed Spotless and generated a JaCoCo report.
- Passed `npm run verify` from `frontend` with Node 22.24.0. TypeScript, ESLint, Prettier, 17 Vitest cases and Vite production build passed. Initial checks caught the ECharts registration alias, test mock lint and history link markup. These were fixed before the successful run.
- Passed Bash syntax checks on the changed scripts, `docker compose config -q` for the default and live configurations (dummy key), browser script syntax and formatting, and local documentation path checks.
- Passed `./ops/scripts/test-discovery.sh` on disposable PostgreSQL 17.12. Seed replay, database connection privilege assertions and stale-network recovery passed. All 16 tests passed (5 execution, 3 discovery and the 8 workspace cases repeated against PostgreSQL).
- Passed `BROWSER_TEST=1 ./ops/scripts/smoke.sh` with Keycloak, Nginx, headless Chrome, PostgreSQL and the delayed fixture. Confirmed ordered SSE previews at 2, 4 and 6 rows, both SVG chart types, a six-row table, SQL, refresh during planning, saved results and cancellation after refresh. An intermediate run was interrupted by a script edit. The final unchanged run also confirmed backend outage detection and recovery.
- Skipped live Gemini calls and performance benchmarks.

## Acceptance · 2026-12-18

The developer explicitly accepted F008 and will push the branch, open the PR and merge it into `main`. The limitations above remain documented. After merge, update local `main` and start the F009 schema RAG discussion on a new branch.
