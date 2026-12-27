# F014 · Clarification and learning in chat

**Done · 2026-12-22 · M2 Explain and remember · R3, R4, R5**

Depends on [F012 Definition retrieval](F012-definition-retrieval.md) and [F013 Private history](F013-private-history.md). Reuse [F011 Shared glossary](F011-shared-glossary.md) for writes. The developer approved decision 2 on 2026-12-22. The developer approved the revised scope on 2026-12-22 to deliver useful answers immediately and keep multi-turn context in F021.

## Goal

Let an analyst finish an ambiguous question after refreshing the workspace and explicitly share a reusable business rule without publishing the rest of the conversation.

For “Top five most ordered products in Maharashtra last year”, show the assumed measure and eligibility, and flag how counting distinct orders could change the ranking. The analyst specifies “Count units. Eligible orders are paid, non-cancelled orders.” Keep the measure, region, period and ranking private. Offer to share only **Eligible orders** with the definition **paid, non-cancelled orders**.

## Design decisions

### 1. When should clarification block an answer? · Approved

The developer prefers answering under visible assumptions and letting analysts revise them. Defer the dedicated Reply field to F021, which carries context across turns. For F014, show the chosen interpretation beside the result and use F013 Edit to rerun a revised question after refresh. Keep the original version. If no defensible analysis is possible, save a focused question without SQL and let the owner supply missing details through Edit.

For “most ordered”, a provisional ranking by units can differ from one by distinct orders. Label the assumed measure prominently and suggest the alternative. This gives immediate evidence but risks an analyst relying on the wrong ranking. The original direct reply proposal avoids that risk by waiting, at the cost of another interaction and earlier conversation handling. This approval revises R3, the F007 clarification example and the M2 demonstration.

### 2. Run privately first and offer a separate shared save · Approved 2026-12-22

The developer explicitly approved answering first to keep one-off work uninterrupted while retaining control over shared changes. Never propose a model assumption as an analyst-supplied rule.

Apply explicit instructions immediately to this request. Show one optional proposal alongside the result for a reusable rule supplied in a new or edited question. Label local overrides in the evidence and distinguish them from shared wording. Default to **Use once**. A mandatory choice before running would let the analysis cite a newly saved term immediately but would interrupt one-off work.

Keep the proposed name and exact wording with the private version across refresh. Resolve an existing name on the server and show its current wording beside the replacement. Require **Add to glossary** or **Confirm replacement** for a write. Use once dismisses the offer. Neither choice reruns analysis or rewrites evidence. Leave detailed editing to the glossary screen.

Treat model suggestions as untrusted data. Bind confirmation to the owner's latest version and the reviewed proposal. Recheck analyst access and use glossary validation, uniqueness and optimistic concurrency. Record the decision and write atomically. Reject stale or repeated actions without another write. If a target changes, disappears or is newly created, require fresh review. Never turn a failed addition into a replacement automatically.

## Observable acceptance checks

- Verify a provisional answer names its assumed measure and an alternative. Missing essential information with no supportable interpretation produces a saved prompt without executing SQL.
- Refresh, reopen and Edit to change the measure. Verify prior evidence survives and generated SQL passes existing validation and execution checks.
- Reject stale edits and confirmations. A different analyst or retired owner cannot revise or confirm. No private context crosses conversations.
- Use once affects the current answer only. Verify the glossary and a second analyst's lookup remain unchanged. A simple date or location filter produces no offer.
- Confirm an addition, then a replacement showing both wordings. Another analyst asking about the exact term sees the new wording. Reopen the original evidence and verify it is unchanged.
- Edit the term on the glossary screen between preview and confirmation. The stale confirmation preserves the intervening edit and offers review. Verify duplicate submissions cannot write twice.

Use deterministic model fixtures, API integration tests and workspace interaction tests. Evaluate live interpretation separately.

## Exclusions

Defer ranking correctness to F015 and general follow-ups on completed answers to F021. Exclude streaming, automatic learning, personal glossaries, model training and changes to F012 matching.

## Implementation walkthrough

1. `SqlGenerator` uses prompt `sql-generation-v3`. SQL responses can include clarification points alongside assumptions and one proposed rule. Essential gaps still return a clarification without SQL. Query validation and execution limits are unchanged.
2. The server checks that the term and definition each occur verbatim in the submitted question. It resolves any previous wording, ID and version from the F012 lookup. It drops invented wording and unchanged offers. Exact quoting can miss paraphrases. The model still judges whether a rule is reusable and which assumptions are reasonable. Review the wording and SQL before relying on either.
3. `QuestionService` stores the proposal and points in the existing private answer snapshot. Older answers need no backfill. V9 adds a nullable decision outside the snapshot. The workspace keeps historical rules visible while limiting actions to the latest version.
4. `POST /api/v1/questions/{id}/glossary` accepts only `expectedVersion` and `decision` (`USE_ONCE`, `ADD` or `REPLACE`). The service locks the active analyst membership, reads the owner's latest snapshot and checks the action. The F011 write and decision commit together. A stale target, changed conversation or repeat action returns 409. Retry the question for a new preview after a glossary conflict. No decision calls the model or reruns SQL.

**Trade-off.** The same membership lock that protects edits also serializes decisions across one analyst's conversations. This keeps retirement and publication ordered. The transaction reads the complete answer, which can be large, but avoids a second source of truth for proposals.

**Interview question.** Why does a version check on the conversation alone fail to prevent an overwrite when another analyst edits the glossary?

## Manual checklist

Use the [demo setup](../DEVELOPMENT.md#run-the-demo) with the original synthetic fixtures. Set `GEMINI_API_KEY` in the ignored root `.env` before `docker compose up --build`. Open http://localhost:8081 in two browser profiles with separate analyst accounts. Live questions consume quota. Use a fresh term if the sample already exists.

1. Ask “Show the five most ordered products.” Inspect the chosen measure and alternative above the result. Refresh, Edit to specify distinct orders, then compare versions. Check the original evidence remains intact.
2. Ask “Count customers meeting our internal blue-tier rule” without defining it. Expect a focused clarification when no rule is available. Refresh and Edit to supply the missing criterion.
3. Ask “Review orders means orders with status pending. List IDs of Review orders.” Expect ID 15 and a preview limited to the rule. Refresh and choose **Use once**. Verify the glossary remains unchanged in both profiles.
4. Retry and choose **Add to glossary**. In the other profile ask “What does Review orders mean?” Verify the exact saved wording and that the private answer is absent from history.
5. Edit the first question to “Review orders means orders with status cancelled. List IDs of Review orders.” Expect ID 14. Check both definitions and choose **Confirm replacement**. Repeat the second analyst's lookup and reopen the first answer to verify its original evidence.
6. For a conflict, propose pending again. Before confirming, change the term to completed on the other profile's glossary screen. Confirmation must fail without overwriting completed. Retry to review the new wording.

## Verification · 2026-12-22

- Passed in `backend/insightflow-app` with `./mvnw -o -B -ntp spotless:apply verify`. 182 tests, zero failures, errors or skips. Includes PostgreSQL and Redis Testcontainers, gateway fixtures, retirement, ownership, duplicate decisions, concurrent term creation and stale versions.
- Passed in `frontend` with `npm run verify`. Type checking, lint, formatting, 30 tests and production build passed. An initial unused callback parameter lint failure was fixed before rerunning.
- Reviewed changes and passed `git diff --check`. Automated verification did not include live Gemini calls or browser walkthroughs. Fixture tests exercise response handling and cannot measure live interpretation quality.

## Acceptance · 2026-12-22

The developer explicitly accepted F014. Exact quotation can miss paraphrased rules. Live interpretation quality remains unmeasured. F015 covers analytical correctness and F021 adds conversational replies.
