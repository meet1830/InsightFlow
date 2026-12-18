# F009 Schema-aware query planning

**2026-12-18 · Approved → In development → Awaiting manual testing → Done**

The developer explicitly approved full-schema prompting for F009 and moving pgvector to F010. This supersedes the initial pgvector decision for schema retrieval. Retain the original record path for continuity.

## Goal and trade-offs

Give F006 all eight authorized F004 tables, columns, reviewed descriptions and join relationships. One small catalog avoids retrieval misses and embedding infrastructure. Compared with the F006 vocabulary-only baseline, extra tokens and distracting metadata could affect quality. Revisit selective retrieval behind a context provider if schema growth, measured accuracy, cost or latency justify it.

Reuse the F005 gateway, F006 typed output and correction policy, F007 validation and SQL, and F008 workspace. Exclude embeddings, vector storage, business definitions, new query shapes and UI changes.

## Acceptance criteria

- Capture the complete permitted schema in the model request. No raw comments, row values or restricted fields. Reuse one snapshot for correction and plan versioning.
- Denied callers and unavailable catalogs never reach the model. Refresh changes apply on the next request. Stale plans remain blocked.
- Verify both supported shapes against F003 references, clarification and denial handling, and existing workspace tests. Separate offline evidence from opt-in live comparison.

## Implementation

1. The analyst-protected planner calls `SchemaContextProvider` once. `FullSchemaContextProvider` reads the current F004 snapshot. Discovery enforces grants, identifiers and exact foreign keys. The provider checks all eight tables, accepts only the fixture types and substitutes reviewed text from `prompts/schema-v2.properties`. Keep that vocabulary aligned with future migrations. An unknown type or missing description stops planning as schema unavailable.
2. `plan-v2` receives the schema as structured JSON alongside the question, metrics, states and demo date. Database comments remain available through admin inspection. Changing a comment can change the snapshot version but cannot edit the model-facing descriptions.
3. A JSON fence correction reuses the same context. Java normalizes the typed draft with the original version. F007 independently rejects stale plans and still owns SQL, state restrictions and calculations. No schema data is added to browser responses.

## Verification on 2026-12-18

- Maven initially lacked permission for cache locks. The first rerun reached Spotless while test edits were still underway and failed formatting. After formatting, `./mvnw -B -ntp -o com.diffplug.spotless:spotless-maven-plugin:3.1.0:apply verify` from the backend module passed with 69 tests and none skipped.
- `./ops/scripts/test-discovery.sh` passed 17 tests with none skipped. These included 3 PostgreSQL discovery tests, 6 execution tests including prompt coverage and both reference calculations, and 8 workspace tests also in the backend suite.
- Diff reviewed and `git diff --check` passed. No UI or transport changes. Browser smoke and live model calls were skipped. Live quality and token differences remain unmeasured.

## Manual acceptance

From the repository root use Java 25 and Docker. Run `./ops/scripts/test-discovery.sh` for disposable PostgreSQL with deterministic drafts. For a debugger inspection, break in `StructuredQueryPlanner` before generation and inspect `input.schema` in the planner test. Expect eight tables, 29 columns and seven foreign keys.

For live testing follow the [Gemini setup](../../README.md#gemini-chat-integration). Live calls send synthetic questions and approved metadata and consume quota. Run `./ops/scripts/test-gemini.sh planning` and check for `plan-v2` and a passing Maharashtra trend. Rebuild the backend before testing in the [workspace](../../README.md) with live mode enabled as an analyst.

- Ask “What was monthly net revenue in Maharashtra for the last six completed months?” Expect June–November 2026 with ₹600, ₹500, ₹300, ₹200, ₹300 and ₹240.50 in order.
- Ask “Which five categories had the highest return rate in Maharashtra for the last six completed months?” Expect Electronics 100%, Apparel 66.67%, Footwear 50%, Home 25% and Beauty 20%.
- Omit the period and expect clarification. Ask for restricted customer details and expect denial without results.
- For a failure experiment run `./mvnw -Dtest=StructuredQueryPlannerTest#refreshedCatalogWithUnreviewedFieldStopsBeforeAnotherGeneration test` in `backend/insightflow-app`. The first request succeeds. The next sees a new field and stops before another model call.
- Compare the synthetic trend with the same live planning command on F008 at `4e51a7d` using the same model in a separate checkout. Record outcomes and token usage for both versions. A single matching example cannot establish accuracy parity.

**Interview question** — Why can the planner see a relationship without permission to execute an arbitrary join? Explain the separate responsibilities of catalog filtering, typed planning and execution validation.

## Acceptance

The developer accepted F009 on 2026-12-18 and will push the local commit and handle the PR and merge. No live comparison figures were reported. Maintain the reviewed vocabulary alongside schema changes. Next up after merge is F010 business knowledge RAG with pgvector.
