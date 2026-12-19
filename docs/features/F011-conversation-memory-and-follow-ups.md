# F011 Conversation memory and follow-ups

**Awaiting manual testing · 2026-12-18** · [Core requirements](../REQUIREMENTS.md#f008f011--workspace-retrieval-and-conversation)

## Goal

Let an analyst reopen a conversation, answer a clarification or refine an analysis without restating every filter. Show exactly which values came from the previous turn. Preserve the original answers.

## Decisions

The developer approved conversation persistence including one active analysis per thread and year-over-year comparison on 2026-12-18. These preserve existing history, prevent competing replies and support the two-period demo. The developer then explicitly approved structured memory and requested implementation. Approved → In development.

### History and concurrency

[F008](F008-analytics-workspace-streaming-and-charts.md) currently gives an analysis its conversation ID. Keep the existing PostgreSQL history and migrate each saved analysis into turn one, retaining IDs, questions, batches and citations. Give subsequent analyses independent IDs, a conversation reference, question and ordered turn number. Keep SSE, rows and cancellation specific to an analysis.

Offer New conversation and a reply composer in the open thread. Load ordered turns in pages. Submit replies against the last seen turn ID and check it atomically with append. Allow one active analysis per thread. Return 409 for a stale or busy thread so two tabs cannot silently change the meaning of “that”. Separate conversations can run concurrently. Branching from arbitrary answers would require a tree and a way to select the intended parent.

### Bounded context and resolution

Keep one structured analytical state per thread, recoverable from saved turns. Include the latest completed or empty plan and at most one pending clarification with validated partial fields and missing reason. A new clarification updates that draft. A successful analysis replaces the base and clears the draft. Failures, cancellations and denials contribute no fields. A definition can answer “What does that metric mean?” using [F010](F010-business-knowledge-rag.md) and leaves the analytical state intact.

Use the existing planning call to identify a fresh request, refinement or clarification reply and propose explicit field changes. Java merges only compatible fields, freezes inherited absolute dates and labels inherited values in the UI. Explicit changes win. A self-contained request starts fresh. Ask when the reference is ambiguous or missing. A transcript window supports richer references but can drop the relevant plan and reintroduce untrusted text. Structured state cannot resolve “use the third answer from yesterday”.

Apply F002 ownership and analyst checks before loading context. Recheck current scope on history, replies, rows, streams and cancellation. Hide inaccessible answers and exclude their context. Resolve all-authorized scope anew. Use current F009 schema and F010 definitions and repeat F006 normalization and F007 validation before execution. Never send prior SQL, rows, raw transcripts or credentials as memory.

### Same period last year

The [demo](../REQUIREMENTS.md#the-demonstration-we-want-to-give) needs two periods. F007 currently accepts one interval per plan. F011 limits comparisons to monthly net revenue. Java derives the prior calendar year from the base bounds and executes both validated intervals under current access in one analysis. Show both series, actual dates and corresponding table values. Keep gaps and publish success only when both queries succeed. Reusing saved rows saves a query but can mix old and current data. A single shifted trend would omit the requested side-by-side comparison.

Exclude new metrics, ranking comparisons, arbitrary period pairs, cross-thread recall, vector search over chats and background summarization.

## Acceptance criteria

1. Migrate a standalone F010 answer, reopen it, append a reply and refresh. Both answers retain their own rows, sources and status without reexecution.
2. With the demo clock, ask for monthly Maharashtra net revenue for the last six completed months, then “Compare that with the same period last year.” Verify June–November 2026 and June–November 2025 against F003 reference calculations. Show inherited metric, state, grouping and base dates. Preserve missing months as gaps.
3. On a single trend, ask “Karnataka instead”. Only the state changes. A fresh standalone ranking defaults to current authorized scope. A ranking missing its period accepts “June 2026” as a reply. “Compare that” in an empty thread asks for clarification without executing.
4. Interleave two threads with different states. Race two replies to the same turn. Verify isolation, one accepted append and no duplicate execution. Cancel a reply and confirm the previous answer remains usable.
5. Foreign IDs yield the same 404 as missing IDs. Reduce scope and verify inaccessible data cannot reach the UI, planner or execution through history or follow-ups. Reject forbidden overrides. Inspect deterministic gateway inputs after a long thread to confirm the context bound.
6. Cover merge rules with unit tests, migrations and reference results with PostgreSQL integration tests, REST and SSE with workspace tests, and restored turns, labels and comparison charts with frontend tests. Keep live Gemini checks separate.

## Memory alternative considered

Spring AI [deprecated ChatMemory in 2.1.0](https://docs.spring.io/spring-ai/reference/memory/chat-memory.html), the project version. Its [Session API](https://docs.spring.io/spring-ai/reference/memory/session/index.html) can manage message history and compaction. This could help with references to older wording. Our gateway returns draft plans before Java validation and execution. Replaying drafts alone would omit the actual applied dates and execution outcome. Session integration would still need to select authorized state and reconcile it with saved analyses.

Prefer deriving bounded context from the existing analysis records. Persist missing clarification fields alongside the turn. Compare follow-up accuracy on identical fixtures before claiming a quality advantage for either design.

## Implementation walkthrough

1. Flyway V4 decouples analysis IDs from conversation IDs and starts the new sequence above saved IDs. V5 backfills the title as the original question, adds the conversation foreign key and enforces unique turn numbers per conversation. Existing answer JSON, citations and result batches stay in place. Pre-F011 clarifications lack partial fields and require restating the request.
2. `POST /api/v1/analyses` starts a thread. `GET /api/v1/analyses/threads/{conversationId}` returns up to ten snapshots newest first. Pass `before` equal to the oldest loaded turn number for the next page. The UI shows earlier turns chronologically and fetches their rows when expanded.
3. POST to the same thread URL with CSRF and `{"question":"Karnataka instead","lastAnalysisId":"17"}`, substituting the actual latest ID. The service checks ownership, extracts only eligible fields and rechecks the head under a conversation row lock before appending. The transaction commits before worker submission. A foreign thread returns 404. A busy or changed head returns 409. Events, rows and cancellation retain their per-analysis URLs.
4. `plan-v4` adds REFINE, ANSWER, DEFINE_CURRENT and COMPARE to the typed draft. INHERIT distinguishes an omitted state from an explicit reset to all authorized regions. Intent implies the approved metric and grouping. Stored period bounds are absolute. Fresh questions use standalone actions. Definitions and failed turns leave the most recent analytical answer intact.
5. Comparison executes the current interval then its prior-year counterpart through F007. Month-end boundaries stay at month-end across leap years. Earlier-period rows begin at `answer.rowCount`, with metadata in `details.previous`. A second-query failure removes all provisional batches. The two reads use separate transactions and could see different snapshots on a changing source. F003 is static. The workspace retains the 100-row chart threshold and paginates larger tables.

## Automated verification · 2026-12-18

- Backend `./mvnw -o spotless:apply verify` passed 80 tests with zero skipped, including migration of a populated H2 fixture, ArchUnit, MockMvc, SSE, memory bounds across pages and a concurrent reply race. An intermediate formatting check failed after edits during the run. Reformatted and reran the suite successfully.
- `./ops/scripts/test-discovery.sh` passed 24 tests with zero skipped on isolated PostgreSQL, including 12 workspace tests that also run in the backend suite. PostgreSQL startup exercised fresh migrations. Upgrade of a populated PostgreSQL volume remains a manual check.
- Frontend `npm run verify` passed type checking, lint, formatting, 20 tests and production build. Vite warned about the lazy chart chunk at 545.97 kB minified, 186.93 kB gzip.
- `BROWSER_TEST=1 ./ops/scripts/smoke.sh` passed with Chrome, Keycloak, Nginx, PostgreSQL and deterministic planning. Checked all twelve monthly amounts against F003, SSE, refresh, cancellation, clarification recovery, switching threads and backend outage recovery.
- Reviewed the diff and ran `git diff --check` successfully. Live Gemini calls skipped. These results establish application behavior for fixture drafts. They do not measure how accurately Gemini selects actions or emits explicit overrides.

## Manual acceptance

Follow [demo setup](../../README.md#run-the-demo) with the seeded fixture. On an existing volume use `./ops/scripts/analytics.sh migrate` and `docker compose up --build --wait`. Do not reseed an existing dataset. For interactive planning enable the opt-in live overlay as described in the README. It consumes Gemini quota. For an offline automated walkthrough run `BROWSER_TEST=1 ./ops/scripts/smoke.sh` with Docker, Chrome and frontend dependencies installed.

- [ ] Sign in as Alice. Reopen an existing F010 answer if available. Verify the original question, citation, SQL and rows still open.
- [ ] Start the first Maharashtra monthly revenue example. Reply “Compare that with the same period last year.” Check inherited fields and both June–November intervals. November values should be ₹240.50 for 2026 and ₹550 for 2025. Refresh, expand the first answer and confirm it still has six rows.
- [ ] Reply “What does that metric mean?” then “Karnataka instead”. Expect a cited definition, then a Karnataka trend with the same dates. The comparison itself is a one-turn operation.
- [ ] Start a separate conversation with “Top five categories by return rate”. Refresh after the period clarification and reply “June 2026”. Expect inherited top five and all authorized states. Switch back to the first conversation and verify its state stayed independent.
- [ ] Open the same thread in two tabs. Submit in one and then reply from the stale tab. Expect a conflict and no duplicate analysis. Cancel a fresh reply and confirm earlier results remain available.
- [ ] Sign out fully and sign in as Bob. Alice’s saved workspace URL should be unavailable. In a new thread “Compare that” should require clarification.

## Learning handoff

Explain why the model sees a small representation of applied fields while the application retains every turn. A transcript could resolve older references but may replay failed drafts, grow in cost and obscure the origin of filters.

**Interview question** — Why is a conversation row lock insufficient on its own when two tabs submit “Karnataka instead”? The lock serializes writes. Comparing the supplied last analysis ID under that lock also proves that the reply still refers to the answer the analyst saw.
