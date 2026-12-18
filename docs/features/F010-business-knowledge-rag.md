# F010 Business knowledge RAG with pgvector

**2026-12-18 · Approved → In development → Awaiting manual testing → Done** — The developer chose Git-managed definitions for V0.1. This keeps wording changes reviewable alongside calculation changes and defers admin editing. Developer explicitly approved Spring JDBC for query control, glossary fallback for availability and standalone answers for direct access to definitions.

## Goal and dependencies

An analyst can ask “How do late refunds affect net revenue?” and see the same sourced rule on a monthly trend. A July refund reduces the original June order's revenue. The worked F003 order therefore contributes ₹600 to June after two ₹200 refunds against ₹1,000 captured.

Keep F002 access checks, F003 calculations, F005 opt-in Gemini access, F006 typed planning, F007 validated SQL, F008 history and streaming, and F009 full authorized schema context. Limit the glossary to net revenue and category return rate (settled units divided by purchased units on completed orders). Exclude new calculations, glossary editing UI, document uploads, conversational references (F011), schema vectors and hybrid ranking (F025).

## Approved direction and trade-offs

1. **Version definitions in Git (approved).** Seed immutable application database revisions keyed by metric and version with reviewed wording, aliases, an F003 source reference and calculation identifier. Reject changed content under an existing version. Bind each supported Java calculation to its approved revision. Replace duplicated formula prose in the planning prompt and AnalysisSql with the shared revision. Changes require deployment. Admin CRUD would allow faster edits but needs a publication and compatibility workflow.
2. **Use exact cosine search in the application database.** Enable pgvector there and use Spring JDBC for explicit scope, revision and embedding filters. Spring AI supplies embeddings via the approved gemini-embedding-001. A generic VectorStore would reduce custom SQL but leave us responsible for revision consistency. Two entries give little reason to maintain an approximate HNSW index. Reconsider after measuring growth.
3. **Build vectors explicitly.** Provide an idempotent setup command separate from startup. Key vectors by revision, model and dimension. Publish a complete compatible set atomically and preserve the previous set on failure. Keep live calls opt-in. Automatic startup embedding is convenient but couples boot to provider availability.
4. **Support standalone definitions in the workspace.** Add a typed definition intent. Return the reviewed text and citation directly without analytics SQL, chart or date requirements. Showing definitions only alongside results would simplify the contract but force analysts to run a query to learn a term.
5. **Keep known metrics usable during outages.** If vectors are absent or embedding fails, supply the two authorized current definitions directly and record the fallback. This costs prompt space but preserves the existing demo. If the approved revision itself is missing or incompatible, stop before execution and explain why.

## Request flow

Authorize before embedding. Retrieve at most two eligible definitions by question similarity, using a relevance cutoff checked against examples. Supply them as untrusted data alongside the separate F009 schema. Reuse one snapshot on correction. Similarity alone cannot select a metric. Preserve clarification for bare “revenue” and reject unsupported metrics. Require the typed metric to match a supplied, authorized and calculation-compatible revision. Stop on mismatch. Java retains all SQL and permission decisions.

Stream retrieval progress. Persist the actual definition text, metric, version and source with the answer. Display that citation after reload even when a newer revision exists. Leave legacy answers readable without fabricated provenance.

## Observable acceptance and planned verification

- Ask the late-refund question and check the citation and absence of analytics execution. Run both F006 shapes and compare results with F003 references, including partial returns. Verify the workspace displays the matching revision on each answer.
- Test paraphrases, bare revenue, unknown metrics and malicious glossary instructions with deterministic model fixtures. Verify no unsafe execution, no embedding for unauthorized users and no cross-owner history reads.
- Use the existing disposable Compose PostgreSQL suite with real pgvector to verify ordering, scope filtering, repeat indexing, aborted rebuilds and incompatible revisions. Disable embeddings and verify the fallback. Remove a required revision and verify execution stops.
- Check REST, SSE, cancellation, reload and legacy answers with backend and frontend tests. Compare captured planning inputs with F009. Keep live retrieval checks separate and record model, dimensions, prompt, versions, sample questions and misses.

## Implementation

1. `MetricDefinition` in analytics.api binds the two calculation identifiers to reviewed Git revisions. Both AnalysisSql and the planner use these constants. For a change, add a revision number, review its F003 reference and SQL together, update reference tests and reindex. Application startup seeds missing rows and rejects different serialized content under an existing revision. History stores the actual citation and wording. Old snapshots without a citation still show their previous definition.
2. The setup script enables vector in the application database as the database owner. Flyway V2 creates revisions and PostgreSQL V3 adds embeddings. H2 tests use V2. The isolated Docker suite exercises both migrations. The one-off `--index-glossary` process skips worker recovery, embeds before opening the publication transaction, upserts the complete set and exits. Repetition consumes quota but creates no duplicate keys.
3. BusinessGlossary checks the analyst role and compares stored text to Git before retrieval. In V0.1 both entries are shared across analysts. JDBC filters current keys, model and dimensions, then orders up to two entries by exact cosine distance below 1 (positive similarity). This conservative cutoff excludes orthogonal fixture vectors. It has no live calibration. Missing vectors or a provider error use the approved pair. A mismatched revision or a model-selected metric absent from the retrieved set stops planning. A fallback cannot restore an unavailable chat model.
4. F009 supplied metric names alongside the full schema. The captured plan-v3 request now carries the reviewed definitions alongside that same schema. Java handles DEFINE_NET_REVENUE and DEFINE_UNIT_RETURN_RATE before period resolution. An active PLANNING snapshot describes retrieval. The terminal DEFINITION event carries details.citation without an answer, result rows or SQL. Numerical answers keep their old fields and add the same citation to Sources.

## Manual acceptance

Follow [demo setup](../../README.md#run-the-demo) and [indexing](../../README.md#business-definitions-and-pgvector). Keep live keys local. Use synthetic questions. The browser fixture runs separately without credentials for Gemini.

1. Before first indexing, enable live chat and ask Alice's workspace “How do late refunds affect net revenue?” Expect the original order month, F003 and version 1, no SQL or chart. Check the backend log for the unindexed fallback. After indexing, repeat and reload. A saved answer must retain the citation.
2. Ask “What was monthly net revenue in Maharashtra for the last six completed months?” Check six rows including ₹240.50, then compare Sources with the definition. Ask “Which five categories had the highest return rate in Maharashtra for the last six completed months?” Verify the unit-based rule under Sources.
3. Ask “What does category return rate mean?” Expect the settled unit numerator and purchased unit denominator without a date question. Ask for bare revenue and expect clarification. Ask for an unsupported loyalty score and expect no execution.
4. As Bob, open Alice's saved URL and expect no answer. Cancel a pending question as Alice and refresh to confirm it remains cancelled.
5. For an isolated failure experiment run `./ops/scripts/test-discovery.sh`. BusinessGlossaryIT interrupts the second embedding during rebuild and checks the earlier ranking, injects an embedding outage and checks the two-entry fallback, then tests rejection of tampered text in a separate transaction.

**Interview question** — Why can an embedding outage safely fall back to two validated definitions while a changed definition under an existing revision must stop planning?

## Verification

- `cd frontend && npm run verify` passed type checking, lint, formatting, 18 tests and the production build. The existing lazy chart chunk warning remains (527.25 kB before gzip).
- `BROWSER_TEST=1 ./ops/scripts/smoke.sh` passed with disposable Compose services, Chrome and the deterministic gateway. Verified Sources, definition-only response and reload, trends, rankings, cancellation, backend outage and recovery.
- A loopback HTTP fixture exposed that the Spring AI 2.1.0 adapter omits taskType on the Gemini request. Use one model with provider defaults on both paths. The test checks the actual input text, model and 768 dimensions on the wire. The chat fixture checks the plan-v3 instructions and definition text on correction.
- Live Gemini calls, paid quota use, live index creation and retrieval quality evaluation were skipped. No measured improvement over F009 is claimed. Migration tests used disposable volumes. The developer's existing database was untouched.
- `cd backend/insightflow-app && ./mvnw -o -B -ntp spotless:apply verify` passed 74 tests, Spotless, packaging and JaCoCo reporting. Fixed the planner fixture's checked exception and replaced null startup arguments in recovery tests with real normal and indexing arguments.
- `./ops/scripts/test-discovery.sh` passed 21 PostgreSQL tests including 3 pgvector tests and 9 workspace tests also covered by the backend suite. The existing Compose harness exercises the actual extension installation and separate database grants.
- Reviewed the diff and ran `git diff --check`.

## Acceptance

The developer explicitly accepted F010 on 2026-12-18 and requested a local commit. Live retrieval quality and cutoff calibration remain unmeasured. After the developer merges the PR, start discussion of F011 conversation memory and follow-ups.
