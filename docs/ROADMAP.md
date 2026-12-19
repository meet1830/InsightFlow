# InsightFlow development roadmap

Read [REQUIREMENTS_2.0.md](REQUIREMENTS_2.0.md) first. After this roadmap, open [PROGRESS.md](PROGRESS.md) and the active feature record it links. The requirements define the product, this document defines the proposed work order, and the tracker records actual progress.

## How to use the plan

- R1–R6 are product requirements. M1–M4 are cumulative demonstrations. Each F-number identifies one independently reviewable feature. Start at F032 to preserve all original F001–F031 references, including unbuilt work. The old backlog is not a prerequisite.
- Before implementation, compare the current code, tests and stored data with this plan. Record evidence for what to keep, adapt, remove or defer. Discuss cleanup and migration risks before changing code. Reuse verified work. If a row is already satisfied, link the evidence and seek acceptance without rebuilding it.
- Follow the order below unless progress records a blocker or an agreed change. “Needs” lists direct dependencies within the milestone. Each milestone builds on the preceding demonstration. A dash means no additional dependency.
- At discussion time create one permanent feature record using the ID and a descriptive name, for example `docs/features/F032-application-foundation.md`. Link it from the tracker. Use the row as a starting point for goals, exclusions, alternatives, design decisions and reproducible checks. A roadmap row does not approve a design.
- Apply the [engineering baseline](REQUIREMENTS_2.0.md#4-engineering-baseline) throughout. Include the user interface, API, persistence, failure handling and access tests relevant to each outcome. Use deterministic model responses in CI. Document what the developer should learn and verify manually.

## M1 · Ask and verify

Deliver a private question-to-table workflow against one automatically discovered source. Keep open-ended investigation for M3.

| Feature | Requirement | Needs | Intended outcome and acceptance example |
| --- | --- | --- | --- |
| F032 Application foundation | R1–R6 | — | Make the Java backend and browser client reproducible. From a clean checkout start the app, check health, run both test suites and confirm a missing dependency produces an actionable error without exposing secrets. |
| F033 Identity and private access | R1 | F032 | Verify sign-in and sign-out. Enforce independent roles in services. Anonymous requests fail, an admin alone cannot analyze and a dual-role account can. |
| F034 Team administration | R1 | F033 | Let admins list users, add a verified email for analyst access and remove access. Test an existing session immediately after removal and deny analyst access to the user list. |
| F035 Analytics source and fixtures | R2, R3 | F032 | Connect an isolated read-only analytics database. Seed the eight-table example reproducibly, verify reference calculations and demonstrate that the reader cannot write or access application data. |
| F036 Schema discovery | R2 | F035 | Discover business tables, columns, descriptions, types, keys and relationships. Add a column without application registration and observe it after automatic refresh. Handle a removed column without relying on stale metadata. |
| F037 Model integration | R3 | F032 | Use Spring AI through a testable provider boundary. Exercise typed responses, malformed output and timeout with fixtures. Record usage and duration when available. Live model calls remain opt-in. |
| F038 SQL generation | R2, R3 | F036, F037 | Turn a question and schema into candidate SQL or an explicit clarification. Generate a new projection from discovered metadata. Inspect the candidate in tests without executing unvalidated SQL. |
| F039 SQL validation | R3 | F038 | Validate each candidate against the current schema and supported read operations. Reject writes, multiple statements, unsafe functions and unknown objects before execution. Include adversarial model output. |
| F040 Bounded execution | R3 | F035, F039 | Execute only validated queries. Return typed rows with column metadata. Enforce 30 seconds and 10,000 returned rows per query. Test empty, exactly full, truncated and timed-out results and connection release. |
| F041 Question workspace | R1, R2, R3 | F034, F040 | Connect sign-in, question, generation and execution to a dynamic table and SQL view. Display assumptions, dates, filters, limits and failures. Verify ownership through the API as well as the browser. |

**Demonstrate** “Latest five orders” with stable ties, then ask for a newly added column without deploying code. Show a denied write and removal of a signed-in user.

## M2 · Explain and remember

Make answers understandable, reusable and privately accessible. Shared learning comes from confirmed business context.

| Feature | Requirement | Needs | Intended outcome and acceptance example |
| --- | --- | --- | --- |
| F042 Shared glossary | R5 | — | Analysts can search, create, edit and delete terms on a dedicated screen. Show author and time of the latest change. Prevent silent overwrites from stale edits. |
| F043 Definition retrieval | R3, R5 | F042 | Answer definition questions and use current terms in calculations. List the wording actually used. Verify a changed term affects a new answer and an unrelated lookup needs no term. |
| F044 Private history | R1, R4, R5 | F043 | Reopen a question with original SQL, rows, assumptions and definition wording after a glossary change. A second analyst cannot retrieve the answer by ID. |
| F045 Clarification and learning in chat | R3, R4, R5 | F043, F044 | Clarify material ambiguity and resume an incomplete request after refresh. Offer exact wording for shared additions or replacements. Verify “use once” leaves shared knowledge unchanged and confirmation benefits another analyst. |
| F046 Analytical correctness | R3, R5 | F045 | Demonstrate joins, annual grouping, ratios and rankings without question-specific templates. Check refunds, duplicate joins, stable ties, zero denominators and date boundaries against independent calculations. |
| F047 Charts and evidence | R3, R4 | F044, F046 | Show useful charts with units and exact periods, alongside the table, SQL and limitations. Fall back to the table for unsuitable shapes. Verify empty and truncated results cannot mislead. |

**Demonstrate** the four analyst questions in [section 6](REQUIREMENTS_2.0.md#6-release-rehearsal). Clarify “most ordered”, save a definition from chat, edit it on the glossary screen and reopen the earlier answer.

## M3 · Investigate and revise

Move from individual questions to an investigation whose next step depends on measured results.

| Feature | Requirement | Needs | Intended outcome and acceptance example |
| --- | --- | --- | --- |
| F048 Investigation lifecycle | R1, R4 | — | Persist bounded asynchronous work and stream progress. Disconnect, reconnect and cancel. Verify isolation, cancellation of outstanding work, overload handling and a recoverable status after restart. |
| F049 SQL correction | R3, R4 | F048 | Repair correctable mistakes using sanitized feedback and revalidate every replacement. Stop repeated failures, never retry denials and count repairs against the investigation budget. |
| F050 Adaptive investigation | R3, R4 | F049 | Check a business premise and choose dependent queries from intermediate results. Ask before expanding the objective. Stop on insufficient evidence or budget exhaustion. A simple detail request stays simple. |
| F051 Evidence-backed findings | R4, R5 | F050 | Link numerical claims to results. Show definitions, assumptions, limitations and failed checks. Separate hypotheses from findings. Withhold marketing attribution data and verify that the answer avoids unsupported causal claims. |
| F052 Conversational reanalysis | R4, R5 | F051 | Carry forward unaffected context, rerun affected calculations and explain changes. Use the latest terms on both sides of comparisons. Exercise stale tabs, independent threads and an explicit change of region. |
| F053 AI evaluation | R3, R4, R5 | F052 | Run a repeatable benchmark covering unseen questions, corrections, clarification and denial. Score correctness separately from execution success. Report conditions and failures, separating fixtures from live calls. |

**Demonstrate** the founder's revenue question with two different causes. Show different follow-up queries, a cancellation and a revised comparison using an updated shared definition.

## M4 · Deliver and verify

Complete the analyst's workflow and capture reproducible engineering evidence.

| Feature | Requirement | Needs | Intended outcome and acceptance example |
| --- | --- | --- | --- |
| F054 Report download | R1, R6 | — | Generate a readable owner-only report with findings, charts or tables, definitions and limitations. Change the data and glossary, then download the original report without rerunning it. |
| F055 Email delivery | R1, R6 | F054 | Send the same report to the owner's own email, show delivery status and recover from mail failure. Test unauthorized delivery and duplicate requests with a test mail service. |
| F056 Reliability and capacity | R1–R6 | F055 | Exercise concurrent lookups, investigations and deliveries. Simulate outages and restarts. Document recovery, resource limits, latency percentiles, throughput and the first measured bottleneck. |
| F057 Release and portfolio | R1–R6 | F056 | Reproduce the complete workflow from a clean setup. Verify migrations, backup restoration and the release rehearsal. Supply setup steps, architecture and sequence diagrams, API examples, demo and measured results with limitations. |

**Demonstrate** the complete private analysis, revision, download and email journey, including a failed delivery and recovery. Record manual acceptance before declaring the first version complete.

## After the working version

Use [the later product and engineering roadmap](REQUIREMENTS_2.0.md#5-good-to-have-after-the-first-release) to choose the next experiment. Redis, Kafka and gRPC remain explicit learning goals. Assign new feature IDs when planning that work. Preserve existing IDs and records if sequencing changes.
