# InsightFlow development roadmap

Read [REQUIREMENTS.md](REQUIREMENTS.md) first. After this roadmap, open [PROGRESS.md](PROGRESS.md) and the active feature record it links. The requirements define the product, this document defines the proposed work order, and the tracker records actual progress.

## How to use the plan

- R1–R6 are product requirements. M1–M4 are cumulative demonstrations. Each F-number identifies one independently reviewable feature.
- Follow the order below unless progress records a blocker or an agreed change. “Needs” lists direct dependencies within the milestone. Each milestone builds on the preceding demonstration. A dash means no additional dependency.
- At discussion time create one permanent feature record using the ID and a descriptive name, for example `docs/features/F002-identity-and-private-access.md`. Link it from the tracker. Use the row as a starting point for goals, exclusions, alternatives, design decisions and reproducible checks. A roadmap row does not approve a design.
- Apply the [engineering baseline](REQUIREMENTS.md#4-engineering-baseline) throughout. Include the user interface, API, persistence, failure handling and access tests relevant to each outcome. Use deterministic model responses in CI. Document what the developer should learn and verify manually.

## M1 · Ask and verify

Deliver a private question-to-table workflow against one automatically discovered source. Keep open-ended investigation for M3.

| Feature | Requirement | Needs | Intended outcome and acceptance example |
| --- | --- | --- | --- |
| F001 Project foundation | R1–R6 | — | Make the Java backend and browser client reproducible. From a clean checkout start the app, check health, run both test suites and confirm a missing dependency produces an actionable error without exposing secrets. |
| F002 Identity and private access | R1 | F001 | Verify confidential PKCE login, Redis session continuity, expiry, outages and Keycloak logout. Enforce independent roles in services. Anonymous requests fail, an admin alone cannot analyze and a dual-role account can. |
| F003 Team administration | R1 | F002 | Let admins list users, add a verified email for analyst access and remove access. Test an existing session immediately after removal and deny analyst access to the user list. |
| [F003.1 Public registration and administrator promotion](features/F003.1-public-registration-and-admin-promotion.md) | R1 | F003 | Replace manual admission with open signup and automatic analyst access. Promote and demote users, hide and protect bootstrap, prevent self-demotion and verify removal survives repeat login. |
| F004 Analytics source and fixtures | R2, R3 | F001 | Connect an isolated read-only analytics database. Seed the eight-table example reproducibly, verify reference calculations and demonstrate that the reader cannot write or access application data. |
| F005 Schema discovery | R2 | F004 | Discover business tables, columns, descriptions, types, keys and relationships. Add a column without application registration and observe it after automatic refresh. Handle a removed column without relying on stale metadata. |
| F006 Model integration | R3 | F001 | Use Spring AI through a testable provider boundary. Exercise typed responses, malformed output and timeout with fixtures. Record usage and duration when available. Enable live Gemini calls by default in the application. Keep normal CI offline. |
| F007 SQL generation | R2, R3 | F005, F006 | Turn a question and schema into candidate SQL or an explicit clarification. Generate a new projection from discovered metadata. Inspect the candidate in tests without executing unvalidated SQL. |
| F008 SQL validation | R3 | F007 | Validate each candidate against the current schema and supported read operations. Reject writes, multiple statements, unsafe functions and unknown objects before execution. Include adversarial model output. |
| F009 Bounded execution | R3 | F004, F008 | Execute only validated queries. Return typed rows with column metadata. Enforce 30 seconds and 10,000 returned rows per query. Test empty, exactly full, truncated and timed-out results and connection release. |
| F010 Question workspace | R1, R2, R3 | F003, F009 | Connect sign-in, question, generation and execution to a dynamic table and SQL view. Display assumptions, dates, filters, limits and failures. Verify ownership through the API as well as the browser. |

**Demonstrate** “Latest five orders” with stable ties, then ask for a newly added column without deploying code. Show a denied write and removal of a signed-in user.

## M2 · Explain and remember

Make answers understandable, reusable and privately accessible. Shared learning comes from confirmed business context.

| Feature | Requirement | Needs | Intended outcome and acceptance example |
| --- | --- | --- | --- |
| F011 Shared glossary | R5 | — | Analysts can search, create, edit and delete terms on a dedicated screen. Show author and time of the latest change. Prevent silent overwrites from stale edits. |
| F012 Definition retrieval | R3, R5 | F011 | Answer definition questions and use current terms in calculations. List the wording actually used. Verify a changed term affects a new answer and an unrelated lookup needs no term. |
| F013 Private history | R1, R4, R5 | F012 | Start a conversation, retry and edit it under one ID. Reopen earlier versions with original SQL, rows, assumptions and definition wording after a glossary change. Retain failures and clarifications. Another analyst cannot read or revise it. |
| F014 Clarification and learning in chat | R3, R4, R5 | F012, F013 | Answer with visible assumptions and alternatives. Block only when essential context is missing. Resume via Edit after refresh. Offer exact wording for shared additions or replacements. Verify “use once” leaves shared knowledge unchanged and confirmation benefits another analyst. |
| F015 Analytical correctness | R2, R3, R5 | F005, F014 | Use declared column choices to explain business-language mappings or ask for clarification. Demonstrate joins, annual grouping, ratios and rankings without question-specific templates. Check refunds, duplicate joins, stable ties, zero denominators and date boundaries against independent calculations. |
| F016 Charts and evidence | R3, R4 | F013, F015 | Show useful charts with units and exact periods, alongside the table, SQL and limitations. Fall back to the table for unsuitable shapes. Verify empty and truncated results cannot mislead. |

**Demonstrate** the four analyst questions in [section 6](REQUIREMENTS.md#6-release-rehearsal). Explain the interpretation of “most ordered”, save a definition from chat, edit it on the glossary screen and reopen the earlier answer.

## M3 · Investigate and revise

Move from individual questions to an investigation whose next step depends on measured results.

| Feature | Requirement | Needs | Intended outcome and acceptance example |
| --- | --- | --- | --- |
| F017 Investigation lifecycle | R1, R4 | — | Persist bounded asynchronous work and stream progress. Disconnect, reconnect and cancel. Verify isolation, cancellation of outstanding work, overload handling and a recoverable status after restart. |
| F018 SQL correction | R3, R4 | F017 | Repair correctable mistakes using sanitized feedback and revalidate every replacement. Stop repeated failures, never retry denials and count repairs against the investigation budget. |
| F019 Adaptive investigation | R3, R4 | F018 | Check a business premise and choose dependent queries from intermediate results. Ask before expanding the objective. Stop on insufficient evidence or budget exhaustion. A simple detail request stays simple. |
| F020 Evidence-backed findings | R4, R5 | F019 | Link numerical claims to results. Show definitions, assumptions, limitations and failed checks. Separate hypotheses from findings. Withhold marketing attribution data and verify that the answer avoids unsupported causal claims. |
| F021 Conversational reanalysis | R4, R5 | F020 | Support direct replies to clarifications and references across the preceding answer, including individual result rows and cells. Carry forward unaffected context, rerun affected calculations and explain changes. Use the latest terms on both sides of comparisons. Exercise stale tabs, independent threads and an explicit change of region. |
| F022 AI evaluation | R3, R4, R5 | F021 | Run a repeatable benchmark covering unseen questions, corrections, clarification and denial. Score correctness separately from execution success. Report conditions and failures, separating fixtures from live calls. |

**Demonstrate** the founder's revenue question with two different causes. Show different follow-up queries, a cancellation and a revised comparison using an updated shared definition.

## M4 · Deliver and verify

Complete the analyst's workflow and capture reproducible engineering evidence.

| Feature | Requirement | Needs | Intended outcome and acceptance example |
| --- | --- | --- | --- |
| F023 Report download | R1, R6 | — | Export selected responses or all in one conversation as an owner-only PDF with complete saved content, including tables and charts. Change the data and glossary, then download the original report without rerunning it. |
| [F024 Conversation improvements](features/F024-email-delivery.md) | R1, R4, R5, R6 | F023 | Use a full-screen workspace with independent history and chat scrolling, account popover and light and dark themes. Show follow-ups in a conversation with independent versions for each question. Switch versions to restore saved branches. Scroll to load older conversations and search across private branches. Inspect formatted and original SQL. Check monochrome light and dark modes and drawer connectivity recovery without idle polling. Trace a follow-up through the modular frontend and verify unchanged workflows. |
| F025 Reliability and capacity | R1–R6 | F023 | Exercise concurrent lookups, investigations and report downloads. Simulate outages and restarts. Document recovery, resource limits, latency percentiles, throughput and the first measured bottleneck. |
| [F026 Release and portfolio](features/F026-release-and-portfolio.md) | R1–R6 | F025 | Reproduce the complete workflow from a clean setup. Verify migrations and the release rehearsal using operator-configured Gemini for live analysis. Supply setup steps, architecture and sequence diagrams, API examples, a walkthrough and measured results with limitations. |
| [F027 Portfolio dataset and guided exploration](features/F027-portfolio-dataset-and-guided-exploration.md) | R1–R4 | F025 | Explore richer synthetic data through a schema drawer and editable starters. Compare regional declines in a follow-up and clarify unavailable dates. Use one shared V2 seed, verify all four starters live and keep the upgrade explicit. |

**Demonstrate** the complete private analysis, revision and PDF download journey, including recovery from an interrupted investigation. Record manual acceptance before declaring the first version complete.

## After the working version

[F028 AWS portfolio deployment](features/F028-aws-deployment.md) follows F025–F027 and covers R1–R6. Verify local memory limits, harden the public demo, provision reproducibly and rehearse recovery and teardown within the Free plan period.

Email delivery is deferred until an internal or enterprise deployment needs integrated report sharing.

Use [the later product and engineering roadmap](REQUIREMENTS.md#5-good-to-have-after-the-first-release) to choose the next experiment. Redis caching, Kafka and gRPC remain explicit learning goals. Assign new feature IDs when planning that work. Preserve existing IDs and records if sequencing changes.
