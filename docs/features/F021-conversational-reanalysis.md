# F021 · Conversational reanalysis

**Done · 2026-12-25 · M3 · R4, R5**

Depends on [F020 Evidence-backed findings](F020-evidence-backed-findings.md), merged in #31. Build on [F013 private history](F013-private-history.md), [F014 clarification](F014-clarification-and-learning-in-chat.md), [F012 definition retrieval](F012-definition-retrieval.md) and [F019 investigation limits](F019-adaptive-investigation.md).

## Goal

An analyst can answer a clarification or revise a completed analysis without retyping the question. After “Compare net revenue in Maharashtra for 2024 and 2025”, a reply of “Gujarat instead” changes only the region. Show what changed and let the analyst inspect both versions.

## Design decisions

### 1. Reply and context · Approved

**Storage approved · 2026-12-25.** The developer chose application-managed PostgreSQL. Reuse version ownership and lifecycle checks and avoid synchronizing a second message store. Keep every submitted version indefinitely under F013, including failures and cancellations.

**1A and 1B approved · 2026-12-25.** The developer approved cumulative analytical context and bounded history to preserve confirmed constraints across long conversations while limiting model input. For each reply use the current version’s cumulative context, the latest unanswered clarification, up to two recent analyst messages from the current analysis and up to three verified measurements with periods and relevant limitations from the latest applicable answer. Include grouping, ranking and limits in context. Use prior measurements only to resolve references. Exclude stale findings after a scope change. Omit hypotheses, SQL, raw result sets and old glossary wording from routine context. Refresh definitions by name. Edit resets context. Failed and cancelled runs cannot replace established context.

Start with 8 KiB of UTF-8 serialized conversation context, excluding the new reply and existing investigation inputs. Drop older messages first, then whole optional findings with their caveats. Ask for clarification if a reference cannot be resolved or required context cannot fit. Never silently drop confirmed constraints. Test these initial limits with offline fixtures.

**1C approved · 2026-12-25.** The developer wants follow-ups to cover the complete preceding response, including individual results beyond the three default findings. A reference identifies what the analyst saw even if fresh data would change the ranking.

Implementation approach. Resolve references against the authorized saved version before recalculation. Include all checks, table rows and cells, chart points, findings, explanations, definitions, assumptions, limitations and displayed query details as possible targets. Select only relevant excerpts within 8 KiB. Preserve evidence labels and caveats. A cited hypothesis remains unverified and saved SQL is never an executable instruction. Preserve the target across a clarification.

Use visible one-based row numbers across pages, matching existing cell links. Resolve “second row” as row 2 and “second row on page 2” as row 52 with the current 50-row pages. Ask which check, column or item when ambiguous. Never guess missing or truncated data. Resolve the entity before rerunning, so a change in rank cannot silently switch the subject.

Add Reply to the latest completed answer and both clarification paths, before SQL and after intermediate checks. Send the reply with the conversation ID and expected version. Reuse the owner check, lock and version increment in QuestionService. Keep the original reply visible. Retry repeats the same contextual request. Edit replaces the full request. Older versions remain readable.

Save a bounded summary per version with the objective, confirmed measures, periods, filters, local instructions and pending clarification. Keep assumptions separate. Ask the existing generation call to return updated fields and explicit replacements alongside its decision. Validate shape and size in Java, preserve omitted fields and show the field differences. Ask for clarification when an essential replacement is ambiguous. Treat all context as untrusted. For older records start from the saved question and any pending prompt.

This adds a summary contract and risks model misinterpretation. Replaying recent messages is simpler but can lose an early constraint or reintroduce a superseded filter. A separate rewrite call would consume investigation budget.

### 2. Recalculation and definitions · Approved

The developer approved fresh investigation on 2026-12-25. Recomputing keeps comparisons consistent without tracking dependencies between saved calculations.

Run the revised objective afresh under existing limits, authorization, validation, cancellation and evidence rules. Match current glossary terms from the carried request and reply together, including metric names omitted from a short reply. Use one snapshot throughout the run and both comparison periods. Show changed wording alongside scope changes and cite fresh results. Preserve previous snapshots.

This can repeat work, but selective reuse would require proving that data, scope and definitions still match. Exclude result caching, cross-thread memory, branching, automatic glossary writes and F022 benchmarking.

## Observable acceptance checks

- Refresh after a missing-period prompt, reply “2024 and 2025” and verify the original measure and region reach execution. Also answer a clarification raised after a successful check and verify the saved earlier evidence remains accessible.
- Switch Maharashtra to Gujarat, then change only the measure. Inspect SQL bindings, retained dates and change summaries across versions. An ambiguous essential change prompts before execution.
- Change the shared net revenue definition between turns. Reply with only a region. Verify both periods use the new rule, the old answer retains its wording and values, and the reply creates no glossary entry.
- Submit two replies from the same version. Only one creates a run. The stale tab sees a conflict and can reopen the latest version. Reject replies during active work and return 404 to a different owner without starting work.
- Alternate two conversations with different pending prompts. Verify no context crosses threads. Retry a failed reply with its context intact and verify Edit can replace the objective.
- Ask about the second product, change the source ranking and verify the next run still targets the previously displayed product. Check row 52, a chart point and a finding outside the default three. Ask about a hypothesis and verify it stays labeled as unverified.
- With two plausible tables ask about row 2. Require clarification before SQL, then reply “the second check” and verify the correct saved row. Reject missing rows without inventing a value.
- Exceed two messages and exercise the 8 KiB boundary. Preserve early confirmed filters and explicit references or clarify before running.
- Cover these paths with offline model fixtures, API and workspace tests, including progress, cancellation and evidence links.

## Implementation walkthrough

1. The React workspace submits `POST /api/v1/questions/{id}/versions` with `{"expectedVersion":1,"reply":"Gujarat instead"}`. An edited question and a reply are mutually exclusive. Empty replies fail with 400. The workspace retains the draft on conflict and offers **Open latest version**.
2. QuestionService locks the analyst and checks the conversation owner, active state and version before appending a queued version. Migration V11 adds the immutable parent reference and JSON memory. A composite foreign key keeps the parent in the conversation. Retry reuses the parent. Edit clears it.
3. The worker reads the authorized snapshot. SavedReferences selects relevant positions before any new calculation. Conversation measures serialized UTF-8 bytes and drops older messages and optional findings first. Missing rows or ambiguous checks can produce a saved clarification without calling Gemini.
4. SqlGenerator sends the bounded context with the existing first decision. Prompt v13 requests explicit field changes. Java checks sizes and duplicate keys, merges returned fields and exposes changes. Subsequent checks and correction share the same context and glossary snapshot. Explanation-only responses use a separate plain-text result, with no generated SQL. The normal analysis path still validates every query.
5. The completion update saves response and memory together. Failed and cancelled attempts cannot replace their parent’s context. The browser reopens completed versions through the existing progress stream and protected reads. The API exposes change descriptions and keeps internal memory private.

## Verification · 2026-12-25

- Backend from `backend/insightflow-app` with JDK 25 and Docker Desktop. `./mvnw -o -B -ntp spotless:apply verify` passed 276 tests, zero failures, errors or skips. Includes PostgreSQL migration, API ownership and version conflicts, retry isolation, glossary refresh, budget, paged references, chart order, architecture and offline model tests. The initial run failed one obsolete prompt assertion. Updated that test for v13 and reran the suite.
- Frontend from `frontend` on Node 22.24.0. `npm run verify` passed type checking, lint, formatting, 48 tests and the production build. One intermediate run exposed an event stream setup race in the reconnect test. It now waits for subscription before simulating disconnect. Vite still warns about the chart chunk exceeding 500 kB.
- Reviewed the diff and ran `git diff --check`. Automated verification used no live Gemini calls. Fixtures verify context selection and wiring. They do not measure how reliably Gemini interprets phrasing or applies the selected entity to SQL.

## Manual checklist

Set `GEMINI_API_KEY` in the ignored root `.env`, run `docker compose up --build` at the repository root and open [localhost](http://localhost:8081). Use the demo analyst account from the [README](../DEVELOPMENT.md#run-the-demo). Use synthetic data only. Live requests consume provider quota.

- [ ] Ask “Show the latest five order IDs ordered by placement time and then ID, both descending.” On the original fixtures row 2 is order 13. Reply “Show order details for the second row.” Inspect the ID in the bindings and reopen version 1. Ask “Explain the SQL” on a table and check the explanation against the saved query.
- [ ] Ask “Compare completed order counts for Maharashtra for November 2025 and November 2026.” Reply “Gujarat instead”, then “Group by day”. Inspect the filter, dates and **What changed**. Retry should retain the context. Edit to a standalone question and verify old filters disappear.
- [ ] Ask a question missing an essential input, such as “Compare orders for my two selected regions, ask me which ones before running.” Refresh and answer the prompt. Repeat with a different conversation and check isolation. Cancel a running revision and retry.
- [ ] In a multi-check answer ask “Investigate row 2” and supply the check when prompted. Try “row 99999” to exercise a missing reference. Expect a clarification and no new SQL.
- [ ] Use a synthetic glossary term in a two-period comparison. Edit its wording in the glossary. Reply “Compare those years again” and check both periods, the changed definition and unchanged history.
- [ ] Open the same version in two tabs. Reply in one and then the other. Expect a conflict in the second with no duplicate run. Open the latest version and verify the first reply. A different analyst must not be able to open the URL.

## Limitations and learning

Position resolution uses English ordinals from first through tenth and numeric forms such as “row 52”. It handles common item names, chart positions and numbered checks. New phrasings and semantic references depend on the model. A single selected check is supported per positional request. Explicit saved rows, SQL and measured findings are supplied only for the synthetic source. A wide excerpt can require a narrower request. Treat generated explanations as model interpretations. Check the actual SQL, assumptions and evidence before relying on them.

**Trade-off.** Storing the full answer makes exact references possible while the model sees only selected context. Reading and decoding a large saved table still costs application memory. Java validates changes structurally. It cannot prove that every generated field or SQL predicate captures the analyst's intent.

**Interview question.** Why store a reply’s parent version separately from its generated context? Explain how a failed attempt, a changed ranking and a stale browser tab each affect the next run.

## Acceptance · 2026-12-25

The developer explicitly accepted F021 and will push and merge the local commit. Individual manual checklist results were not reported. F022 should evaluate live interpretation of references and preservation of constraints separately from offline fixture results.
