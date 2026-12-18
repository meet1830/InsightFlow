# F006 — Structured query planning

**Done · 2026-12-17** · The developer explicitly accepted F006 after offline checks and live Gemini verification.

## Goal and boundaries

Turn one analyst question into a typed candidate plan or an explicit reason to stop. A candidate describes the requested analysis. Only F007 can authorize and execute it. See the [Core requirements](../REQUIREMENTS.md#3-v01-core).

Reuse [F002](F002-authentication-authorization.md) independent roles, [F003](F003-synthetic-analytics-dataset.md) metric definitions and demo clock, [F004](F004-database-connectivity-schema-discovery.md) approved metadata and the [F005](F005-spring-ai-integration.md) model gateway. No business data queries, SQL generation, public endpoint, UI, retrieval index, history or follow-up resolution. F007 owns execution policy and join checks, F008 the workspace and F009–F011 retrieval and memory.

## Design decisions

### 1. Support two analyses first — approved

On 2026-12-17 the developer chose predefined analysis shapes for predictable validation against F003. Keep the contract extensible for additional combinations later.

Use an analyst-protected Java service in analysis. Read SchemaCatalog.forPlanning() once, retain its version and expose only approved concepts supported by the snapshot. Treat metadata as data. Send the question and available vocabulary separately from the versioned planning instructions. Use one typed ModelGateway call for intent and extraction. Map the untrusted response to a candidate in analytics.api so analytics never depends on the model adapter.

| Intent | Metric and grouping | Ordering and limit | Suggested view |
| --- | --- | --- | --- |
| Trend | Net revenue by order month | Month ascending, one row at most per requested month | Line |
| Ranking | Unit return rate by category | Unrounded rate descending, category ID ascending, explicit top N from 1 to 10 | Bar |

Allow one optional shipping state equality filter. Omission means all permitted states. Never drop an unrecognized filter. Require an explicit calendar period or last N completed months. Java resolves half-open dates in Asia/Kolkata using the F003 demo reference date. Keep the original period and resolved dates visible. Java derives ordering and limits from intent and N. Chart hints are advisory and cannot change query fields. No model-supplied joins, formulas, SQL, identity or permissions.

A generic aggregate builder covers more questions but requires rules for every metric and dimension combination. For example, allocating order-level captures to categories needs a new business definition. The two shapes cover the demo with independently checkable answers. Defer broader combinations until there are reference calculations.

### 2. Clarify missing requirements and disclose assumptions — approved

On 2026-12-17 the developer approved strict clarification until F011 adds context-aware resolution and required visible assumptions so analysts can spot unintended interpretations.

Return one of candidate, clarification, unsupported, denied or failure. Use application-owned messages keyed by reason. Ask one focused question about the first unresolved requirement, such as metric, period or ranking size. Bare “revenue” needs confirmation of net revenue. A missing period never silently inherits the demo window. An unavailable metric gets an explanation. Restricted details and write operations stop without exposing metadata. A follow-up without context needs a standalone question until F011.

Carry applied values and their origins in structured response metadata. Java derives these from the normalized plan. Distinguish explicit choices, resolved dates and defaults. F011 will also identify inherited values. Show applicable assumptions alongside clarifications and answers in F008. Never fill a missing required field just because a default could be disclosed.

For example, for “Which five categories had the highest return rate?” ask “Which period should I use? I’ll include all regions you’re authorized to view unless you specify a state.” For a completed trend, show the actual date range, demo reference date for relative windows, shipping scope and any automatically selected chart. Keep the internal exclusive end date distinct from the inclusive last day shown to the analyst.

Defaults reduce turns but can change the question. A clarification ends this call and the analyst can submit a complete question again.

### 3. Allow one narrow correction — approved

The developer explicitly approved one format correction on 2026-12-17 to balance recovery, latency and cost.

Allow one additional generation only for a clearly correctable response format error. Reuse the original question, snapshot and reference date with an application-owned error code. Never replay raw output. Recheck the entire replacement and stop on any second failure.

F005 INVALID_RESPONSE covers multiple causes. Distinguish recoverable formatting errors at the gateway before enabling correction. Fail closed on unknown fields, forbidden content or unclassified failures. Never retry clarification, unsupported requests, denial, REFUSED (including truncation), timeouts or other provider failures. Zero corrections costs less but loses recoverable answers. More attempts increase latency and the risk of changing intent.

## Acceptance examples and checks

- With the demo clock, “What was monthly net revenue in Maharashtra for the last six completed months?” yields a monthly ascending trend filtered to Maharashtra from 2026-06-01 inclusive to 2026-12-01 exclusive. Test January rollover and a mid-month clock too.
- “Which five categories had the highest return rate?” asks for the period. Adding “June through November 2026” yields the ranked plan with limit five and the F003 tie-breaker. A request for 11 must never silently become 10.
- Verify the period clarification discloses the default region scope without inventing dates. For the Maharashtra trend, show June 1 through November 30, 2026, based on December 1, 2026 in Asia/Kolkata. Identify Maharashtra as requested and the line chart as automatic. Verify response metadata in F006 and visible rendering in F008.
- Verify ambiguous revenue, unknown metric, unsupported filter, restricted customer details and a write request produce no candidate. Changing a chart hint leaves the analysis unchanged.
- Verify anonymous, viewer and admin-only callers cannot reach discovery or the model. Unavailable required metadata stops before generation. No path executes analytics SQL against business rows.
- Use deterministic gateway fixtures and adapter tests for one-call success, correction success, repeated malformed output, unexpected SQL fields, refusal and timeout. Assert call counts and sanitized logs. Keep live Gemini checks separate and opt-in.

## Implementation and verification

The analyst-protected StructuredQueryPlanner reads one F004 snapshot and sends only the approved vocabulary, reference date and question to plan-v1. PlanDraft captures model choices. PlanningPeriod resolves inclusive ISO date pairs or completed months. Java assigns fixed ordering, limits and display metadata. QueryPlanner.Candidate keeps the chart and disclosure list separate from analytics.api.QueryPlan. F007 must revalidate the candidate against current authority and schema.

The only correctable case is a complete, strictly valid analysis draft enclosed in a single Markdown JSON fence. The gateway signals JSON_FENCE and the planner sends JSON_ONLY once. This deliberately sacrifices recovery of ambiguous malformed output to avoid retrying unknown fields or refusals. The two supported states match the seed. Explicit dates are interpreted by the model and validated by Java. A syntactically valid response can still misread the question. Fixtures exercise behavior for supplied drafts and do not measure interpretation quality.

- Initial sandboxed Maven attempt could not lock the local cache. With cache access the first verification exposed numeric enum coercion and a mock catalog conflict with the admin controller. Fixed both using Jackson 3 EnumFeature and an isolated method-security test context. An intermediate compile using the older enum flag failed.
- Passed from backend/insightflow-app with Java 25 using `./mvnw -ntp spotless:apply clean verify`. All 52 tests passed with zero skips, including 19 planner and 13 gateway cases, plus architecture checks. Spotless passed and JaCoCo generated a report.
- PostgreSQL integration tests were outside the default suite and were not run. No frontend or HTTP changes.

## Manual verification update

The developer passed both offline suites. Direct Maven failed before generation because the key was in the root `.env` and absent from the shell environment. Extended the existing Gemini helper with a planning option. Shell syntax passed and an invalid option produced usage. The first live helper run received HTTP 503. A separate rerun passed PlanningLiveIT (one test, zero failures), verifying the Maharashtra net revenue plan and dates. No provider retry was added to the application.

## Manual checklist

From `backend/insightflow-app` with Java 25, the first three checks need no credentials or running services.

1. Run `./mvnw -ntp -Dtest=StructuredQueryPlannerTest test`. Inspect the candidate in resolvesTrendAndDisclosesDatesAndOrigins using the IDE debugger. Check Maharashtra, June through November 2026, limit six and the automatic line chart. A table request must leave the query unchanged.
2. Inspect asksForPeriodAndDisclosesDefaultScope. Expect PERIOD and “All authorized regions” with DEFAULT origin. Check ranksByRateAndBreaksTiesById for the completed ranking. Verify viewer, anonymous and admin-only tests pass.
3. Run `./mvnw -ntp -Dtest=SpringAiModelGatewayTest test`. In correctsOnlyFencedJsonWithoutReplayingIt expect JSON_FENCE then SUCCESS. In rejectsUntrustedReplacementAndUnexpectedFields the second draft adds SQL. Expect INVALID_RESPONSE with no third call.
4. Optional live check — from the repository root run `./ops/scripts/test-gemini.sh planning` with GEMINI_API_KEY exported or set on one unquoted line in the ignored root `.env`. Direct Maven invocation only sees the exported key. This sends the synthetic Maharashtra question to Gemini using a fixture catalog. Expect the metric, state and both dates above. Up to two provider calls can consume quota.

**Interview question** — Why is a schema-conforming plan insufficient authority to execute a query? Explain the difference between recognizing intent, checking structural validity and enforcing current permissions and cost limits.

## F007 amendment · 2026-12-17

The developer approved removing the top-ten and four-digit relative month restrictions in [F007](F007-query-validation-and-read-only-execution.md). Earlier limits above describe the original acceptance.
