# F012 — Definition retrieval

**Done · 2026-12-22 · M2 Explain and remember · R3, R5**

Depends on [F011 Shared glossary](F011-shared-glossary.md). Reuse [F007 SQL generation](F007-sql-generation.md) and the [F010 question workspace](F010-question-workspace.md). The developer explicitly approved both proposals on 2026-12-22 to keep retrieval deterministic and preserve authoritative wording.

## Goal and scope

An analyst can ask “What does net revenue mean?” and see the shared wording and source. Asking “Compare net revenue across two years” should apply the same current definition to both years and show it alongside the evidence. Ordinary lookups work without a match.

Keep one current answer per analyst. F013 adds private history, F014 adds resumable clarification and confirmed glossary writes, and F015 expands analytical correctness checks. No new search infrastructure or model training.

## 1. How should we find relevant terms?

Match complete term names within the question, ignoring case and normalizing whitespace, with word boundaries so “rate” misses “corporate”. Include overlapping names as candidates. Read current entries once per request through an analyst-checked internal glossary service, independent of the screen’s pagination. Keep the matched ID, version, name and wording together through generation and display. Release database resources before model work.

This keeps unrelated definitions out of the prompt and needs no additional model call. It can miss paraphrases, implicit dependencies and “AOV” when only “Average order value” exists. Ask for clarification when an essential meaning is missing or conflicting. Never invent a shared definition. A failed glossary read should produce a retryable error, distinct from zero matches.

An alternative is a preliminary model call to select from current term names. It can recognize paraphrases but adds latency, exposes unrelated names and needs a strategy for large lists. Track missed matches before investing in semantic search.

## 2. How should the answer identify what was used?

Extend the existing typed generation reply with a definition-only outcome and references to the candidates used. Send only matched names, wording and request-local references as untrusted data alongside the existing generation input. Omit contributor details. Keep the existing schema discovery prerequisite for this single-call design. A separate definition router could avoid discovery during analytics outages but adds another classification step.

- For a definition answer, require at least one valid reference. Return exact server-held wording labeled “Shared glossary” without generating a table or executing SQL. A missing definition gets a focused clarification.
- For SQL, accept an empty list when no terms apply. Reject unknown or duplicate references and inconsistent response shapes before execution. Keep validation, read-only execution and limits unchanged. References establish the source of the wording. Only checking results against independent expectations can demonstrate correct application of a formula.
- Extend the question API and React workspace with distinct table and definition answers. Render referenced names and definitions as plain text. Save the exact list with F010’s owner-only snapshot. Treat legacy snapshots as tables with no recorded definitions. Re-reading live terms at display time could misrepresent an earlier calculation. Clarifications and failures leave the prior answer intact.

## Observable acceptance checks

Use deterministic model replies in generation and question API tests, real database fixtures for results and React tests for both answer shapes. Keep live evaluation separate.

1. Ask for a mixed-case term beyond the first glossary page. Verify exact wording and source in the API and UI, with no analytics query execution. Delete it and repeat. Expect clarification without fabricated wording.
2. Define a premium customer using ₹50,000 in spending. Include a customer spending ₹60,000 in each test period. Have another analyst raise the threshold to ₹75,000. Reopen the current answer before asking again and verify the original wording. The next comparison excludes that customer in both periods. Check the prompt, bindings, results and displayed definition.
3. Edit a term while generation is paused. The in-flight response shows the version supplied to generation. The next request sees the edit. Omit retrieved but unused terms from the displayed list.
4. Ask “Latest five orders” with an empty glossary and with unrelated terms. Verify stable rows, no required definition and an empty list.
5. Exercise missing and ambiguous meanings, malformed references, hostile definition text and a generated write. Verify safe rendering and no execution on rejection. Deny non-analysts before retrieval and prevent a second analyst from reading either answer type by ID.

## Implementation walkthrough

1. After authorization and schema discovery, `TermMatcher` reads the glossary in one statement. It quotes term names for literal Unicode-aware matching. This scans the glossary per question, a simple trade-off for a small shared vocabulary.
2. `SqlGenerator` sends only matching names and wording under keys such as `d1` in `sql-generation-v2`. SQL requires a unique list of known references, possibly empty. DEFINITION requires a nonempty list and forbids SQL fields. CLARIFICATION carries just the question. Invalid model output fails with HTTP 502. A glossary read failure returns 503.
3. `QuestionService` resolves the answer from the generator output and saves one owner-scoped JSON snapshot. POST /api/v1/questions and GET /api/v1/questions/{id} return TABLE or DEFINITION with a definitions array containing id, version, term and definition. Only TABLE includes query evidence. React renders the wording as text under **Shared glossary**.

**Interview question** — Why keep the matched version and text in memory until the answer is saved? Explain what an edit during a slow model call would do to a second database lookup and why holding a transaction open would waste connections.

## Manual checklist

Use the original synthetic fixtures and a disposable glossary entry. Set `GEMINI_API_KEY` in the ignored root `.env` and run `docker compose up --build` from the repository root. Live questions consume quota and send the question, catalog and matched definitions to Gemini. Open http://localhost:8081 as analyst@example.test and both@example.test in separate browser profiles using the local demo password `demo-only`.

1. Create **Eligible orders** with wording “Count only orders with status completed.” Ask “What does ELIGIBLE orders mean?” Expect the exact wording under Shared glossary, with no result table or SQL section.
2. Ask “Count eligible orders across all dates.” Expect 14 and the completed filter. Bookmark the answer. The other analyst should see an unavailable answer at that URL.
3. Have the second analyst change the wording to “Count orders with status completed or pending.” Reload the first analyst’s bookmark before asking again. Expect the old wording and 14. Repeat the question and expect 15 with the new wording.
4. Ask “Latest five order IDs by placement time then ID, both descending.” Expect 14, 13, 15, 12, 11 without the eligible orders definition.
5. Delete the disposable term and ask for its definition again. Expect a clarification without invented glossary text. Reopen the previous table by its URL to confirm it survived.

## Verification notes

- Frontend `npm run verify` passed type checking, lint, Prettier, 23 tests and the production build.
- The first offline Maven compile could not acquire the sandboxed cache lock. With cache and Docker access, compilation passed. The first full run passed 169 tests before Spotless caught a new test added during verification. Applied formatting and restarted the clean build.
- The database comparison fixture supplies two customers per period spending ₹60,000 and ₹80,000. The deterministic gateway derives the bound value from the retrieved text. PostgreSQL returned counts of 2 and 2 before the edit, then 1 and 1. Another fixture deletes the glossary during generation to verify that the original wording survives. The legacy snapshot check removes the new fields before reopening the answer.
- Offline model fixtures verify the request and response contracts. They cannot establish whether a live model consistently cites the right entries or applies them correctly.
- Backend `./mvnw -o -B -ntp spotless:apply clean verify` passed 170 tests with no failures, errors or skips. Formatting, architecture checks and packaging passed.
- `./scripts/smoke.sh` initially failed because PostgreSQL was still starting when provisioning connected. A fresh run passed, including backend and session recovery. The intermittent Compose startup race remains outside F012.
- Reviewed the diff and ran `git diff --check` successfully.

## Acceptance and follow-up

The developer reported that manual testing passed and explicitly accepted F012 on 2026-12-22.

Literal matching can miss synonyms and scans the glossary on every question. Measure missed terms and lookup costs before changing retrieval. F013 Private history is the next unblocked feature.
