# F013 · Private history

**Awaiting manual testing** · M2 Explain and remember · R1, R4, R5 · 2026-12-22

Depends on [F012 Definition retrieval](F012-definition-retrieval.md), merged in main. Builds on [F010 Question workspace](F010-question-workspace.md). Developer approved the full design on 2026-12-22. Independent snapshots preserve evidence and cursor pagination avoids shifting pages.

## Goal

An analyst can find and reopen an earlier answer after asking another question, signing in again or changing the glossary. Opening an answer shows the evidence saved at the time. Asking the same question again creates an independent answer using current inputs.

## Approved retention decision · 2026-12-22

The developer requires indefinite retention of every successful answer, including after account removal. Retired memberships keep ownership. No administrator, replacement account or other analyst gains access. Measure answer count and total PostgreSQL relation size including indexes and TOAST over time. Storage growth is accepted. No automatic expiry or count limit.

## Approved design

1. **Save each successful answer.** Replace the one-per-owner constraint and upsert with inserts in application PostgreSQL. Keep the existing JSON snapshot and UUID link. Add a sequence for stable newest-first ordering, a server save time and separate question and answer type columns for efficient listing. Index by owner and descending sequence. Backfill the surviving snapshot for each owner, defaulting older records to TABLE with no recorded definitions. V5 has no timestamp, so display “Time unavailable” for migrated answers. Previously overwritten answers cannot be recovered.
2. **List summaries in the workspace.** Add analyst-only `GET /api/v1/questions` with 20 summaries per page (ID, question, type and nullable save time) and an optional opaque next cursor. “Load older” continues below the last sequence. Always scope by the active membership, including when a cursor is supplied. This avoids loading large row sets and keeps new inserts from shifting page boundaries. Offset pagination is simpler but can repeat entries after a new save.
3. **Reuse the existing detail view.** Selecting a question opens `/?answer={id}` through the existing owner-scoped detail API. Show the saved answer and offer a fresh question. Refresh the list after success. Distinguish empty history from a failed list request and allow retry without losing the open answer. Clear private state on session loss and ignore late responses. Keep no-store responses and identical 404s for foreign and unknown IDs.
4. **Retire access while preserving evidence.** In a new Flyway migration remove the V5 retirement trigger and its function. Replace the cascading membership foreign key with a restrictive one. Keep the active analyst recheck and membership lock so a save committed before retirement survives and a save after retirement is denied. Retain full snapshots because rerunning stored SQL could change the evidence.

Exclude failed attempts and clarifications from history. Defer resumable clarification to F014 and conversational revisions to F021. No search, sharing, manual deletion, automatic expiry or report generation in this proposal.

## Acceptance checks

- Upgrade with an existing answer. Its old URL still works and the list shows it once without inventing a date. Verify pre-F012 JSON also renders.
- Ask a calculation using a glossary threshold, edit the threshold and ask again. After signing out and back in, open both from history. Compare each with its original question, SQL, typed bindings, assumptions, column types, rows, truncation flag and cited term versions and wording. Delete the term and change the source data. Reopening still works with no model, glossary or analytics calls. A definition-only answer retains its wording without SQL or rows.
- Save 21 answers, then insert another between page requests. The original 21 appear exactly once across pages. Two successful concurrent submissions remain accessible. Clarification, denial and provider failure add nothing and leave earlier links intact.
- Verify empty, retry and refresh behavior in React. Simulate session loss during a load and confirm no private content returns afterward.
- Check list and detail access through the API. Anonymous and admin-only callers are denied. Another analyst, including one with admin rights, sees only their own list even with a copied cursor. A copied answer ID gives the same 404 as a missing ID.
- Remove the owner during a save. Test both commit orders. Verify directly in PostgreSQL that all committed snapshots remain unchanged and no save succeeds after retirement. Old sessions lose access. Other owners retain their own history. A new identity using the same email inherits nothing.
- Record snapshot count and relation size before and after a known batch of fixture answers. Include the row counts and payload sizes so later measurements are comparable.

## Implementation and verification · 2026-12-22

V7 converts `current_answer` to `answer_history`. The owner lock serializes saves and retirement, with model and analytics work outside that lock. The list returns `items` and a nullable `nextCursor`. Pass the last displayed UUID as `?cursor=...`. The service resolves its position within the current membership. Foreign or missing cursors return an empty page. The query reads up to 21 summaries to decide whether to offer another page of 20. The workspace loads history on expansion and reloads the first page after a successful submission. Close and reopen the panel to pick up other tabs' saves.

- In `backend/insightflow-app`, `./mvnw -o -B -ntp spotless:apply verify` passed 171 tests with zero skips, Spotless and packaging. QuestionApiTest covers stable paging during insertion, cached-response prevention, ownership, re-registration, retired access and reopening the original calculation after dropping its fixture table.
- In `frontend`, initial lint rejected an unused parameter name in a callback type. After fixing it, `npm run verify` passed type checking, lint, formatting, 25 tests and the Vite build. Workspace tests cover retry, pagination, refresh, expiry and reopening.
- One-off PostgreSQL 17 Alpine experiment on a fresh disposable container applied migrations through V6, inserted one legacy JSON answer, then applied V7. Its UUID and JSON survived with TABLE type and unknown time. Two SQL sessions verified lock contention in both retirement orders. Save first retained the answer. Retirement first prevented insertion. Two competing saves for another owner both persisted. This exercised SQL directly, outside the HTTP stack.
- Before the race checks, one 21-byte legacy snapshot occupied 65,536 bytes including table, indexes and TOAST. Adding 100 synthetic JSON snapshots of 50 single-cell rows each (text values 1 through 50, 521 bytes per snapshot including the question) brought the totals to 101 snapshots, 52,121 payload bytes and 147,456 relation bytes. These small fixtures omit SQL and glossary evidence. Real row widths and PostgreSQL page allocation will affect growth.
- Live Gemini, browser acceptance and the full Compose stack were not exercised. Old snapshots overwritten before V7 cannot be recovered. History has no automatic expiry. Each detail request still loads the full bounded answer.

## Manual checklist

1. Follow [demo setup](../../README.md#run-the-demo) with a disposable analyst. Set `GEMINI_API_KEY` in the ignored root `.env` for live questions, run `docker compose up --build` and open http://localhost:8081. Use synthetic inputs only. For offline API checks run `./mvnw -o -B -ntp -Dtest=QuestionApiTest test` in `backend/insightflow-app` with Docker running and dependencies cached.
2. Ask “Show the latest five order IDs ordered by placement time and then ID, both descending.” Expect 14, 13, 15, 12, 11 on the original fixtures. Bookmark the URL. Add a test glossary term “Large order” with wording “Order total at least INR 5000”. Ask “What does Large order mean?” Edit the threshold to 7500 and ask again.
3. Sign out and back in. Open **Private history**. Expect newest first, both original wordings on their respective answers and the original rows, SQL, bindings and assumptions at the bookmarked URL. With more than 20 answers use **Load older**. Block the list GET in browser developer tools and reopen the panel. The open answer should remain visible. Unblock and choose **Retry**.
4. In a second analyst profile open the bookmarked URL. Expect an unavailable answer and no entries from the first analyst in history. Record the original disposable membership UUID from team administration. Remove that account and refresh the first window. Access must end. Check retained counts before and after removal using the query below, substituting the original UUID. Expect the same count.

```sh
docker compose exec database psql -U insightflow -d insightflow -c "SELECT count(*) FROM answer_history WHERE owner_id = '<membership-uuid>';"
docker compose exec database psql -U insightflow -d insightflow -c "SELECT count(*), pg_total_relation_size('answer_history') AS bytes FROM answer_history;"
```

**Interview question.** Why does an owner-scoped cursor remain stable when a new answer arrives, and how does the membership lock prevent a late save after retirement?
