# F011 — Shared glossary

**Done · 2026-12-22 · M2 Explain and remember · R5, R1**

## Goal and boundaries

Give every active analyst one dedicated screen to find and maintain shared business definitions. Any analyst can change any term, including terms whose authors have left. With [open registration](F003.1-public-registration-and-admin-promotion.md), this includes new visitors.

This is the first [M2 feature](../ROADMAP.md#m2--explain-and-remember). Reuse [F002](F002-identity-and-private-access.md) sessions, F003.1 membership checks and [F010](F010-question-workspace.md) signed-in UI and API conventions. No M2 prerequisite.

Leave model retrieval and definition questions to F012, saved answer wording to F013 and chat confirmation to F014. Exclude personal glossaries, approval workflows, revision history and undo.

## Approved design

1. **Search and authoring.** Show a paginated alphabetical list with a case-insensitive literal substring search across names and definitions. Empty search browses all terms. Use a two-field form with a rename option and explicit delete confirmation. Trim both fields, reject blanks and enforce unique trimmed names ignoring case in application PostgreSQL. Preserve display case. This avoids ambiguous duplicates such as AOV and aov. Synonyms and semantic matching would add complexity to basic lookup.
2. **Concurrent changes.** Use a Flyway migration and a JPA entity with a stable ID and version. Return both with each entry from GET /api/v1/glossary. POST creates a term. PUT and DELETE on /api/v1/glossary/{id} require the version originally displayed. Compare it and enforce the version atomically at write time. Return 409 for stale versions or duplicate names with distinct messages, 404 for a deleted entry. Preserve drafts and offer a reload for comparison before resubmission. Last-write-wins risks losing edits. Holding database locks while someone types would block other analysts.
3. **Attribution.** Record a server timestamp and a stable, system-assigned analyst alias per membership, such as “Analyst 4827”. Show the alias on the analyst's own screen and beside their changes. Keep the label on the term after removal and never reassign it. Email is more recognizable but would expose unverified addresses to anyone who registers. Aliases distinguish contributors without identifying them by real name.

Require the current analyst role through `Access.requireAnalyst()` or `Access.requireAnalystAlias()` in the service on every operation and CSRF protection for writes. Derive attribution server-side. Render definitions as plain text. No analytics queries or model calls.

## Acceptance criteria

- Alice creates “Premium customer” with “Lifetime spend of at least ₹50,000”. Bob finds it by “premium” and “spend”, sees Alice's alias and timestamp, renames it and saves ₹75,000. Alice sees Bob's attribution and wording after refresh.
- Alice's stale edit and delete both fail without changing Bob's version. Her draft remains available. A fresh confirmed delete removes the entry. Recreating the same name cannot revive an old edit.
- Reject blank fields and duplicate names, including concurrent creates and conflicting renames. Show an empty result for an unmatched search. Display HTML-like text literally.
- Remove the last editor. Their session loses access and the term and attribution survive. A different analyst can still edit it.
- Verify anonymous, admin-only and revoked callers cannot read or write through the API. Reject missing CSRF tokens on writes. Cover the successful workflow and conflict recovery in the React client and test concurrent writes against PostgreSQL.

## Approval

On 2026-12-22 the developer approved all three proposals and requested implementation. Literal search keeps lookup simple, version checks prevent lost updates, and system-generated aliases protect registration addresses.

## Implementation and API

Flyway V6 assigns existing and new memberships a unique identity number. TeamAccess checks active analyst status and derives the alias. GlossaryService stores the label and server time on each write. The PostgreSQL unique index on lower(term) arbitrates racing inserts and renames. The client version catches stale forms and JPA `@Version` checks the database again during flush, closing the race between reading and writing. This avoids holding locks while a person edits, at the cost of asking them to reconcile competing changes.

Use the signed-in session and send the current `X-CSRF-TOKEN` on writes. Paths below are relative to `/api/v1/glossary`.

| Request | Result |
| --- | --- |
| GET `?q=spend&page=0` | Caller alias, up to 20 alphabetical entries and hasNext. Empty query lists all. |
| GET `/{id}` | Latest id, term, definition, editor, changedAt and version for comparison |
| POST | Send `{"term":"AOV","definition":"Revenue divided by order count"}`. Returns 201 with the entry. |
| PUT `/{id}` | Send both fields and the integer version shown. Returns 200 with the updated entry. |
| DELETE `/{id}?version=0` | Supply the displayed version. Returns 204 on permanent removal. |

Terms allow 160 characters and definitions 4,000 as measured in UTF-16 units. Bad inputs return 400. Missing entries return 404. A 409 distinguishes DUPLICATE from STALE. A deleted entry can be recreated explicitly with a new ID. Drafts stay in memory while switching analyst views and are lost on page reload. Literal search may scan the table. Revisit indexing if measurements warrant it.

## Verification · 2026-12-22

- In `backend/insightflow-app`, `./mvnw -o -B -ntp spotless:apply -Dtest=GlossaryApiTest test` passed four integration tests. The initial compile needed Maven cache lock access outside the sandbox. The focused run exposed duplicate values in Hibernate warnings. Disabled PostgreSQL server error details for the application pool and verified the subsequent warnings omitted the values.
- `./mvnw -o -B -ntp spotless:apply clean verify` passed 162 tests with zero skips, including Flyway on PostgreSQL, concurrent requests, authorization, revocation, stale writes, literal search and pagination.
- In `frontend`, `npm run verify` passed type checks, lint, formatting, 21 tests and the production build. Five glossary tests cover mocked browser interactions including draft recovery, navigation, deletion and revoked access.
- No live model calls. Automated UI tests used mocked responses. Codex did not run a full Compose browser session.

## Manual checklist

1. From the root run `docker compose up --build`. Open [InsightFlow](http://localhost:8081) in two browser profiles and register two disposable synthetic analysts. Open **Shared glossary** in each and check their aliases differ.
2. As Alice add **Premium customer** with **Lifetime spend of at least ₹50,000**. Try adding **premium CUSTOMER** and expect a duplicate warning. Cancel. As Bob search **SPEND** and verify Alice's alias, time and wording.
3. Open the entry for editing in both profiles. Bob saves ₹75,000 first. Alice tries ₹60,000. Expect a conflict. Choose **Load latest version** and compare ₹75,000 beside the preserved ₹60,000 draft. Cancel to keep Bob's wording.
4. Leave Alice's list open. Bob renames the entry to **Premium buyer**. Alice confirms deletion from the old list. Expect rejection. Search **buyer** and check the renamed term survives.
5. In another profile sign in as the local bootstrap administrator using the [demo instructions](../DEVELOPMENT.md#run-the-demo). Check the glossary is unavailable and remove disposable Bob. Bob loses access. Alice can still find the entry with Bob's alias, edit it and delete it after confirmation. Search again and expect no match.

**Interview question.** Why must the server compare the submitted version even when the entity has a JPA version field? Which race does each check catch?

## Acceptance

The developer accepted F011 on 2026-12-22. No outstanding changes were requested. Search indexing remains a potential improvement if the glossary grows. F012 will address definition retrieval.
