# F013 · Private history

**Done** · M2 Explain and remember · R1, R4, R5 · 2026-12-22

Depends on [F012 Definition retrieval](F012-definition-retrieval.md), merged in main. Builds on [F010 Question workspace](F010-question-workspace.md). Developer approved the full design on 2026-12-22. Independent snapshots preserve evidence and cursor pagination avoids shifting pages.

## Goal

An analyst can find and reopen an earlier answer after asking another question, signing in again or changing the glossary. Opening an answer shows the evidence saved at the time. Asking the same question again creates an independent answer using current inputs.

## Approved retention decision · 2026-12-22

The developer requires indefinite retention of every submitted version, including after account removal. Retired memberships keep ownership. No administrator, replacement account or other analyst gains access. Measure answer count and total PostgreSQL relation size including indexes and TOAST over time. Storage growth is accepted. No automatic expiry or count limit.

## Approved design

1. **Preserve existing answers.** Replace the one-per-owner constraint and upsert with inserts in application PostgreSQL. Keep the existing JSON snapshot and UUID link. Add a sequence for stable newest-first ordering, a server save time and separate question and answer type columns for efficient listing. Index by owner and descending sequence. Backfill the surviving snapshot for each owner, defaulting older records to TABLE with no recorded definitions. V5 has no timestamp, so display “Time unavailable” for migrated answers. Previously overwritten answers cannot be recovered.
2. **List summaries in the workspace.** Add analyst-only `GET /api/v1/questions` with 20 summaries per page (ID, question, type and nullable save time) and an optional opaque next cursor. “Load older” continues below the last sequence. Always scope by the active membership, including when a cursor is supplied. This avoids loading large row sets and keeps new inserts from shifting page boundaries. Offset pagination is simpler but can repeat entries after a new save.
3. **Reuse the existing detail view.** Selecting a question opens `/?answer={id}` through the existing owner-scoped detail API. Show the saved answer and offer a fresh question. Refresh the list after submission. Distinguish empty history from a failed list request and allow retry without losing the open answer. Clear private state on session loss and ignore late responses. Keep no-store responses and identical 404s for foreign and unknown IDs.
4. **Retire access while preserving evidence.** In a new Flyway migration remove the V5 retirement trigger and its function. Replace the cascading membership foreign key with a restrictive one. Keep the active analyst recheck and membership lock so a save committed before retirement survives and a save after retirement is denied. Retain full snapshots because rerunning stored SQL could change the evidence.

Defer resumable clarification to F014 and conversational revisions to F021. No search, sharing, manual deletion, automatic expiry or report generation in this proposal.

## Approved revision · 2026-12-22

Developer approved the sidebar and versioned conversation design. This supersedes the initial success-only scope and preserves every submission while keeping history navigable.

The developer requested a fresh home workspace, explicit New conversation, read-only history by default and adjacent Retry and Edit controls. Each history entry represents one conversation. Retrying or editing replaces the displayed result in that conversation. This supersedes the earlier proposal to list retries separately.

### Workspace behavior

- Opening `/` or choosing **New conversation** shows a blank editable question with **Ask**. Clear the selected conversation URL. Create no database record until the first valid submission. Direct links still open the selected conversation.
- Opening **Private history** and selecting a conversation shows its saved question as text with **Retry** and **Edit** side by side. Opening or refreshing performs no analysis.
- **Retry** runs the same question through the normal pipeline using current glossary, schema, validation and data. **Edit** enables the question field with **Save and run** and **Cancel**. Cancel restores the original view without writing. Save and run recalculates the edited question. Disable duplicate submissions while processing.
- Keep one history row and stable URL. Show the latest submitted question and outcome, moving that conversation to the top on submission. Keep previous questions and results accessible through a version selector. A failed run shows its own error, with the previous success available separately. Never present old rows as the answer to an edited question.

### Persistence and boundaries

Use a conversation with an ordered set of attempts. Reuse existing bookmark IDs for migrated conversations. Commit the authorized question, owner, submission time and attempt before invoking generation. If persistence fails, stop and keep the draft visible. Save success evidence, clarification prompts or safe failures including denials and timeouts. Exclude unauthorized or malformed requests, raw provider errors, rejected SQL and stack traces. Preserve unresolved attempts with an unconfirmed outcome after interruption.

Enforce ownership for every read and write including version access. Retain all attempts after retirement. Check the expected current version on retry and edit so stale tabs cannot overwrite newer work. Keep one current attempt per conversation and prevent late results from replacing a newer one. Order history by latest submission and deduplicate on refresh or paging. F014 owns clarification replies and F021 owns contextual follow-ups. Retry and Edit each compute independently.

### Additional acceptance checks

Verify blank home and new drafts create no rows. Check read-only selection, cancellation, recalculation with changed data, one stable link through retries and edits, earlier version access after failure, restart after submission, stale tabs and foreign access to retry, edit and versions.

## Acceptance checks

- Upgrade with an existing answer. Its old URL still works and the list shows it once without inventing a date. Verify pre-F012 JSON also renders.
- Ask a calculation using a glossary threshold, edit the threshold and ask again. After signing out and back in, open both from history. Compare each with its original question, SQL, typed bindings, assumptions, column types, rows, truncation flag and cited term versions and wording. Delete the term and change the source data. Reopening still works with no model, glossary or analytics calls. A definition-only answer retains its wording without SQL or rows.
- Save 21 answers, then insert another between page requests. The original 21 appear exactly once across pages. Two successful concurrent submissions remain accessible. Clarification, validation denial and provider failure remain accessible alongside earlier versions.
- Verify empty, retry and refresh behavior in React. Simulate session loss during a load and confirm no private content returns afterward.
- Check list and detail access through the API. Anonymous and admin-only callers are denied. Another analyst, including one with admin rights, sees only their own list even with a copied cursor. A copied answer ID gives the same 404 as a missing ID.
- Remove the owner during a save. Test both commit orders. Verify directly in PostgreSQL that all committed snapshots remain unchanged and no save succeeds after retirement. Old sessions lose access. Other owners retain their own history. A new identity using the same email inherits nothing.
- Record snapshot count and relation size before and after a known batch of fixture answers. Include the row counts and payload sizes so later measurements are comparable.

## Initial verification before the revision · 2026-12-22

V7 converted `current_answer` to `answer_history`. These measurements cover the initial standalone answers.

- In `backend/insightflow-app`, `./mvnw -o -B -ntp spotless:apply verify` passed 171 tests with zero skips, Spotless and packaging. QuestionApiTest covers stable paging during insertion, cached-response prevention, ownership, re-registration, retired access and reopening the original calculation after dropping its fixture table.
- In `frontend`, initial lint rejected an unused parameter name in a callback type. After fixing it, `npm run verify` passed type checking, lint, formatting, 25 tests and the Vite build. Workspace tests cover retry, pagination, refresh, expiry and reopening.
- One-off PostgreSQL 17 Alpine experiment on a fresh disposable container applied migrations through V6, inserted one legacy JSON answer, then applied V7. Its UUID and JSON survived with TABLE type and unknown time. Two SQL sessions verified lock contention in both retirement orders. Save first retained the answer. Retirement first prevented insertion. Two competing saves for another owner both persisted. This exercised SQL directly, outside the HTTP stack.
- Before the race checks, one 21-byte legacy snapshot occupied 65,536 bytes including table, indexes and TOAST. Adding 100 synthetic JSON snapshots of 50 single-cell rows each (text values 1 through 50, 521 bytes per snapshot including the question) brought the totals to 101 snapshots, 52,121 payload bytes and 147,456 relation bytes. These small fixtures omit SQL and glossary evidence. Real row widths and PostgreSQL page allocation will affect growth.
- Live Gemini, browser acceptance and the full Compose stack were not exercised. Old snapshots overwritten before V7 cannot be recovered. History has no automatic expiry. Each detail request still loads the full bounded answer.

## Revised implementation and verification

V8 adds a conversation per existing answer and preserves bookmarked IDs. Each conversation points to its latest version. The composite foreign key prevents mismatched owners. The membership lock serializes submission with retirement and stale version checks. A short transaction stores the question as UNCONFIRMED before the model call. Only that version can receive its outcome. A crash can leave a question unconfirmed. Reopen to check it or retry explicitly. There is no automatic rerun.

| Operation under `/api/v1/questions` | Contract |
| --- | --- |
| POST | Send `{"question":"Latest five orders"}` for version 1. |
| POST `/{id}/versions` | Retry with `{"expectedVersion":1}`. Include `question` for edits or when rerunning an older question. The expected version always refers to the latest known revision. Stale submissions return 409. |
| GET `/{id}` | Returns latest by default. Use `?version=1` for a specific saved version. Each response includes version and latestVersion. Unknown and foreign versions return 404. |
| GET | Read up to 20 latest summaries, newest submission first. Send the opaque nextCursor as `?cursor=...`. The cursor identifies a fixed attempt, so editing its conversation cannot move that boundary. Refresh history to see changes from other tabs. |

POST failures retain their HTTP status. Recorded failures include conversationId and version in Problem Details. Reopening returns a FAILED version with the safe message. CLARIFICATION versions preserve the prompt. The application retains no rejected SQL or raw provider errors. If the initial write fails, the draft stays visible and generation does not start.

- In `backend/insightflow-app`, `./mvnw -o -B -ntp spotless:apply clean verify` passed 173 tests with zero skips, Spotless and packaging. The 10 QuestionApiTest cases include pre-generation persistence, retry with a changed glossary threshold, historical rows after the source table disappears, stale edits, access boundaries and retained failures.
- In `frontend`, `npm run verify` passed type checking, lint, formatting, 26 tests and the production build after fixing a mock type and two session cleanup regressions. Coverage includes the sidebar, failed retry, cancellation, edits, previous versions and new drafts.
- Disposable PostgreSQL 17 Alpine experiment using SQL directly applied V7 and V8 over a legacy answer. Its UUID, JSON and unknown timestamp survived. Restarting PostgreSQL after committing version 2 preserved its unconfirmed question. After appending 100 more versions, completing version 2 left version 102 current. Retiring the owner retained all 102 rows.
- Combined PostgreSQL relation size for conversation and answer_history including indexes and TOAST went from 122,880 bytes for one legacy answer to 212,992 bytes after one unconfirmed attempt and 100 synthetic 50-row answers in that conversation. Total JSON payload grew from 21 to 52,121 bytes using the small fixtures described above. This measures storage only. A version detail still loads the full bounded result. Live Gemini, browser acceptance and full Compose were not run.

## Manual checklist

1. Follow [demo setup](../DEVELOPMENT.md#run-the-demo) with a disposable analyst. Set `GEMINI_API_KEY` in the ignored root `.env` for live questions, run `docker compose up --build` and open http://localhost:8081. Use synthetic inputs only. For offline API checks run `./mvnw -o -B -ntp -Dtest=QuestionApiTest test` in `backend/insightflow-app` with Docker running and dependencies cached.
2. Open `/`. Expect a blank question. Ask “Show the latest five order IDs ordered by placement time and then ID, both descending.” Expect 14, 13, 15, 12, 11 on the original fixtures. Bookmark the URL. Verify the saved question is read-only. Choose **Edit**, change five to three and cancel. Repeat and choose **Save and run**. Expect three rows, one history entry, unchanged URL and version 2 of 2. Navigate back to inspect the original five rows and SQL.
3. Choose **New conversation**. Confirm a blank draft adds no entry. Add glossary term “Large order” with wording “Order total at least INR 5000”. Ask “What does Large order mean?” Change the threshold to 7500 in the glossary and **Retry**. Verify both wordings through the arrows. Sign out and back in to confirm persistence.
4. Open one saved conversation in two tabs. Retry in the first, then submit an edit from the stale tab. Expect a conflict with the draft still visible. Reopen for the current version. Block the list GET in browser developer tools and select **Refresh history**. Expect the open version to stay visible. Unblock and choose **Retry history**. With over 20 conversations check **Load older**.
5. In a second analyst profile open the bookmarked URL. Expect an unavailable answer and no entries from the first analyst in history. Record the original disposable membership UUID from team administration. Remove that account and refresh the first window. Access must end. Check retained counts before and after removal using the query below, substituting the original UUID. Expect the same count.

```sh
docker compose exec database psql -U insightflow -d insightflow -c "SELECT count(*) FROM answer_history WHERE owner_id = '<membership-uuid>';"
docker compose exec database psql -U insightflow -d insightflow -c "SELECT count(*), pg_total_relation_size('answer_history') + pg_total_relation_size('conversation') AS bytes FROM answer_history;"
```

**Interview question.** Why commit a version before calling the model, and how do version checks and membership locks prevent stale edits and late results from replacing newer work?

## Acceptance

The developer accepted revised F013 on 2026-12-22 and will handle push and merge. F014 Clarification and learning in chat is next. Continue measuring storage growth. Interrupted submissions require an explicit retry. F011 glossary soft deletion remains a separate follow-up.
