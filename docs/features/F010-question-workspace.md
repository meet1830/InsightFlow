# F010 — Question workspace

**Done · 2026-12-22 · M1 Ask and verify · R1, R2, R3**

## Goal and dependencies

An analyst signs in, asks one plain-language question and checks the resulting table against the SQL and assumptions. Complete the [M1 demonstration](../ROADMAP.md#m1--ask-and-verify).

[F003](F003-team-administration.md) and [F003.1](F003.1-public-registration-and-admin-promotion.md) provide current account access and revocation. [F009](F009-bounded-execution.md) executes only validated reads. Reuse F002 sessions, F005 discovery, F007 generation and F008 validation.

## Approved design

The developer explicitly approved all three proposals on 2026-12-22. The synchronous flow and single snapshot demonstrate ownership without introducing job management or full history. Typed bindings keep the evidence tied to the executed query.

1. **One synchronous request.** In the signed-in React view, show analysts a text area for the objective, context and constraints. Submit once with CSRF protection to `POST /api/v1/questions`. Accept question text only. Show pending state and prevent duplicate submission. The application service derives identity from the session, checks analyst access and calls SqlGenerator, SqlValidator and QueryExecutor in order. A clarification stops before validation and leaves the question editable for a fresh submission. A failure stops the chain and returns safe Problem Details with a request ID. No automatic retry. This holds an HTTP request open during model and database work. A job API adds lifecycle and reconnect handling planned for F017.
2. **One current answer per analyst.** After success, recheck access and replace the analyst's previous snapshot in a short application PostgreSQL transaction. Give each answer a new opaque ID. Return the answer directly and support `GET /api/v1/questions/{id}` for an owner reopening its URL. Scope the lookup by both stable account ID and answer ID. Return the same 404 for foreign, replaced and unknown IDs. Use no-store responses. The last successful save wins across tabs. Clarifications and failures leave the saved answer intact, but clear the visible result so it cannot be mistaken for a new answer. This stores potentially large private rows across sign-outs until replacement or account removal. A response-only design avoids storage but cannot demonstrate access denial by ID. Keeping every answer would bring F013 history into M1.
3. **Inspectable evidence.** Render ordered column metadata and positional rows with client-side paging. Preserve decimals and large integers as exact strings on the wire. Distinguish null, empty text and zero. Show row count, truncation, the 10,000-row cap and the 30-second SQL timeout. Present assumptions as model statements. Show executed SQL alongside ordered typed values so analysts can inspect predicates, dates, offsets and limits. Keep placeholders intact. F007 has no separate filter summary. A generated summary is easier to skim but can contradict the query. Render all content as text and exclude private payloads from logs.

Defer glossary, history lists, resumable clarification, charts, streaming, investigation and repair to their roadmap features. No SQL editor or client-supplied execution endpoint.

## Acceptance and verification plan

Use deterministic model fixtures, real PostgreSQL and Redis, direct HTTP tests and browser checks. Keep live Gemini evaluation separate.

- Sign in and ask “Latest five orders”. Compare five rows against fixture orders sorted by placement time and then ID descending, including ties. Check the bound limit. Ask a date-filtered question and match the displayed boundaries to the executed bindings.
- Add a column as fixture owner. Ask for it and see it in the prompt and table without redeployment. Remove it and verify a stale projection fails safely.
- Verify duplicate labels preserve cell positions. Compare no matching rows with a count of zero. Exactly 10,000 rows are complete. With 10,001 matches show a clearly marked preview of 10,000.
- Ask “Most ordered products” with a clarification fixture. Verify no query runs. Supply a write candidate and verify rejection before execution and unchanged data. Simulate model failure and SQL timeout. Show safe errors without partial rows and allow another question.
- A can reopen the saved URL. B, including an administrator with analyst access, gets 404 via API and browser. A's next successful answer invalidates the old URL. Reject anonymous, revoked and non-analyst access and missing CSRF on submission. Remove A while signed in and verify subsequent requests fail, the UI clears private state and late responses cannot restore it.

**Learning question.** Why does checking the analyst role suffice for shared analytics data while reopening a saved result also requires an owner check?

## Implementation walkthrough

- React mounts `Workspace` for the current analyst. A POST sends `{"question":"Latest five orders"}` and the session CSRF header. The UI disables submission during the request. On session loss or account change the component unmounts and aborts outstanding browser requests.
- `QuestionController` checks the request shape. `QuestionService` calls F007 → F008 → F009. A 200 response contains either `clarification` or an answer with `id`, `question`, `sql`, `parameters`, `assumptions`, `columns`, `rows` and `truncated`. Validation rejection returns 422, model failure 502, source or execution failure 503 and statement timeout 504. The UI displays safe details and the request ID.
- Migration V5 creates `current_answer` in the application database. One upsert locks the active analyst membership while replacing the snapshot. The retirement trigger deletes it under the same membership lock. This handles a removal racing with a save without holding a transaction during generation. GET checks the current analyst and queries by both IDs.
- The browser uses `/?answer={id}` and shows 50 rows at a time. The complete bounded result is transferred and stored as JSON. Non-null cells use text with PostgreSQL column types. The row cap does not cap bytes. Wide answers can still consume significant memory. An already open tab can keep an old result visible until navigation or a session refresh detects access loss. Aborting a browser request does not cancel server work.

## Manual checklist

1. From the root, set `GEMINI_API_KEY` in the ignored `.env` and run `docker compose up --build -d --wait`. Live prompts consume provider quota and include the synthetic question and catalog. Open http://localhost:8081 and sign in as a disposable registered analyst. Use another browser profile for a second analyst.
2. Ask “Show the latest five order IDs ordered by placement time and then ID, both descending.” Expect 14, 13, 15, 12, 11 on the original fixtures. Inspect the SQL and limit. Copy the address and reload it. Observe a GET without another model call. Open the address as the second analyst and check the 404 in the Network panel.
3. Ask “Show order IDs placed on or after 2026-01-01 at midnight India time.” Inspect the bound timestamp and assumptions. Verify the old link now fails. Compare “List orders placed after 2099-01-01” with “Count orders placed after 2099-01-01.” Expect no matching rows versus one row containing zero.
4. Ask “Most ordered products” and clarify units versus distinct orders by editing the question. Ask to delete orders. No write may occur. Live model responses can vary. For repeatable clarification, denied SQL, provider failure, added and removed column, and truncation checks, run `cd backend/insightflow-app && ./mvnw -Dtest=QuestionApiTest test` from the root with Docker running. This uses isolated fixtures and no key.
5. As the bootstrap administrator in a separate profile, remove only the disposable analyst. Focus the analyst tab. Expect private results to clear and access to fail. Confirm the bootstrap account has no question form.
6. For a failure experiment run `MODEL_ENABLED=false docker compose up -d --wait backend` from the root. Ask as the remaining analyst and expect a model error with a request ID and no visible stale rows. Restore with `docker compose up -d --wait backend`. A saved URL from before the failure should still work.

## Verification · 2026-12-22

- Backend `./mvnw -o -B -ntp spotless:apply clean verify` passed 161 tests with zero failures, errors or skips. Includes PostgreSQL and Redis Testcontainers, MockMvc, architecture checks and packaging. The first nested list assertion failed despite correct response data. The final assertion checks the ordered first column directly.
- Frontend `npm run verify` passed type checking, lint, formatting, 16 tests and production build. Replaced an ES2024-only deferred promise helper in the test to match the project's ES2022 target.
- `bash scripts/smoke.sh` passed the isolated Compose startup, health, authentication boundary and outage checks with the model disabled.
- Temporary headless Chrome harness against the built UI passed submission, owner reload and foreign 404 handling with synthetic HTTP responses. Actual authorization was tested separately through MockMvc. The SQL timeout is covered by F009 tests and a simulated UI response. No live Gemini request or live signed-in browser journey was run.
- Reviewed changes and checked whitespace.

## Acceptance

The developer accepted F010 on 2026-12-22, completing M1. The developer will push and merge the branch. F011 Shared glossary is next for discussion.

Remaining limitations include memory use for wide results and continued server work after a browser disconnect. Revisit cancellation in F017 and measure memory use in F025.
