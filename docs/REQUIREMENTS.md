# InsightFlow — Virtual data analyst

**Agreed product direction and roadmap · 19 December 2026**

## Start here in a new session

Use this document for product and planning decisions. After AGENTS.md and this document, read [ROADMAP.md](ROADMAP.md) for the feature sequence, then [PROGRESS.md](PROGRESS.md) for live status and the active feature record. The developer agreed to R1–R6, four milestones and a simple production-oriented stack. Discuss and approve each feature design before coding.

### Why build InsightFlow?

The developer is learning Spring Boot and wants a backend-focused Java full-stack portfolio project for AI-enabled engineering roles in India. Deliver a credible demo early enough to use in applications. Learn to explain an industry-style implementation, defend trade-offs in interviews and support résumé claims with reproducible results. Production quality is a goal to demonstrate with tests and measurements. Keep the initial system small enough to understand end to end.

[DataAgent](https://github.com/spring-ai-alibaba/DataAgent/tree/27e7baa85db868a7364a977031f8f705d5988f1c) inspired the virtual analyst experience. Build independent code. Treat the sibling checkout as read-only. Its inspected workflow retrieves knowledge and schema, plans, generates SQL, checks and repairs queries, uses prior results and prepares reports. Simplify orchestration and configuration while retaining open-ended analysis. Chat-confirmed shared learning is our own requirement. The [reference notes](DATAAGENT_REFERENCE.md) describe static inspection, without claims about live accuracy.

The developer chose **model-generated SQL** with server-enforced validation. Preserve the useful example questions as tests. Never make a new question depend on adding another Java intent, SQL template or chart component.

## 1. What should an analyst be able to do?

A founder asks, “Revenue is down in Maharashtra. Should we increase marketing spend?” The analyst supplies the business context once. InsightFlow checks the premise, investigates likely explanations using the company's data and gives the analyst evidence they can inspect, revise and deliver.

If orders held steady while revenue fell, investigate order value and refunds. If campaign spend and attribution are unavailable, explain why the data cannot establish the return on additional spend. A recommendation is optional. The human analyst owns the final judgment.

**Success means a new business question can be answered without a developer adding a query template, a metric or a screen.** A five-row lookup should take one straightforward query. An investigation can require several, with the next question determined by results.

Start with one Indian e-commerce company, one relational analytics source and one model provider. Keep domain rules in business knowledge and database relationships in discovered metadata. Use synthetic data for development and demonstrations.

## 2. Required for the first complete release

### R1 · Admit the team and keep work private

- Allow self-registration with any available valid email and a chosen password. Require no inbox verification or prior admission. Grant analyst access automatically at first authenticated login. Keep sign-out and current service-level access checks. Never give access to existing memberships or private work based solely on an email match.
- Administrators can list users, grant or revoke administrator access while preserving analyst access, and remove accounts. Hide the bootstrap account from user lists and counts. Block removal and demotion of self or bootstrap. Removal ends access through existing sessions and future sign-ins for that identity.
- Administration grants user management only. An administrator also needs the analyst role to analyze data. Analysts alone cannot list users.
- All analysts can read every business table, column and row in the connected analytics database. No manual allowlist, state restriction or per-user filter initially. Shared glossary contributions survive their author’s removal. Only the owner may open a conversation, inspect its progress or results, or download its reports.

**Retention decision · 2026-12-22.** Preserve application database records indefinitely. Use logical removal for user-facing deletes. Account removal revokes access and retains every submitted version under its original membership. Never transfer ownership or expose retired history to administrators. Measure storage growth over time. F013 addresses answer storage. F011 still physically deletes glossary entries and needs a separate change to hide removed terms from browsing and retrieval while retaining their records.

### R2 · Understand the data without repeated setup

- Automatically discover tables, columns, types, descriptions, keys and relationships across the entire connected analytics database. Pick up additions and changes without manual registration. Keep identity, chat and report storage separate.
- [F005](features/F005-schema-discovery.md) reads PostgreSQL catalogs on every internal discovery call through the restricted analytics reader. Keep discovery behind the analyst permission check. [F015](features/F015-analytical-correctness.md) includes small, explicit lists from supported PostgreSQL column constraints and enum types without sampling rows. Treat the labels as untrusted data. Explain a defensible mapping from business language or ask for clarification when the meaning is essential and unclear.
- Use the relevant schema and shared definitions in each analysis. Ordinary queries need no glossary entry. Ask when the data cannot establish a consequential relationship or meaning.
- If the schema changes during an investigation, refresh and validate again or explain what can no longer be answered.

### R3 · Answer a question using generated SQL

- Accept a plain-language objective, context and constraints. Proceed under defensible assumptions, show them and highlight alternatives that could change the decision. Ask before running SQL only when essential information prevents a meaningful answer. Use Reply to answer a clarification or Edit to replace the request.
- Generate SQL for detail rows, filtering, ordering, joins, grouping, aggregates, ratios, rankings and time comparisons. Bind data values where applicable. Validate every query before execution, including corrections.
- Enforce read-only access in the database and application. Reject writes, unsupported statements and unsafe operations. Apply a **30-second timeout and 10,000 returned rows per query**. Mark truncated results and never present a partial calculation as complete.
- Show a table for arbitrary result columns and a chart when helpful. Keep empty results distinct from zero. Let the analyst inspect SQL, dates, units, filters and calculations.

[F016](features/F016-charts-and-evidence.md) keeps the results table visible for every table answer. Select single-series bars and regular time-series lines deterministically from the executed output. Offer a switch when both apply. Preserve chart metadata with the private answer and fall back to the table when a chart is unsuitable.

[F015](features/F015-analytical-correctness.md) keeps analytical self-checks in the generation call. Check join multiplicity, grouping, eligibility, denominators, ranking and local date boundaries against the question and relevant definitions. Resolve named model parameters to ordered typed JDBC bindings before validation. Compare answers with independent calculations on fixed data in tests. Live model accuracy requires separate evaluation.

[F008](features/F008-sql-validation.md) uses JSqlParser, broad analytical reads and an allowlist of safe functions. Inspect every nested query and check source tables against fresh discovery. Use PostgreSQL Parse/Describe on the restricted reader for column, alias and type checks without executing generated SQL.

[F009](features/F009-bounded-execution.md) rechecks analyst access and executes only F008 validated queries. Apply the 30-second limit to the PostgreSQL statement. Read at most one extra row to detect truncation and return an immutable typed table with ordered columns. Discard partial results on failure.

[F010](features/F010-question-workspace.md) connects one question to an inspectable table, executed SQL, typed bindings and model assumptions. [F013](features/F013-private-history.md) records every valid, authorized submission in application PostgreSQL before analysis. The home workspace starts blank. New conversation creates a draft. Saved questions open read-only. Retry recalculates and Edit supports cancellation or saving and running the changed question. Under [F024](features/F024-email-delivery.md), show consecutive questions and answers in a scrolling conversation with one composer. Reply appends a turn. Edit and Retry create versions of the selected turn under the same preceding answer. Switching versions restores their saved continuations without rerunning analysis. Only the active analyst owner may read or revise it. Preserve original evidence, clarification prompts, safe errors and unconfirmed attempts. Reject stale submissions.

**Execution boundary.** Treat prompts, metadata, retrieved content and model output as untrusted. Accept only a single supported read query per step, including safe read-only CTEs where supported. Resolve referenced objects against current schema. Reject unrecognized constructs before execution. Never expose an unrestricted SQL endpoint. A model review cannot grant permission. Check join cardinality, grouping, date boundaries and denominators separately from SQL validity. For correctable errors, pass sanitized feedback, revalidate the replacement and stop on repeated failure. Never repair an access denial.

### R4 · Investigate and revise

- Choose relevant checks and follow leads independently. Ask before expanding the business objective. Keep work bounded across the whole investigation, including retries. Stop on cancellation, exhausted budget or insufficient evidence.
- Show progress. Explain which checks succeeded, which failed and how that limits the conclusion. Separate measured findings from hypotheses. Tie numerical claims to supporting results.
- Let the analyst revise an assumption, change scope or supply missing context in the same conversation. Preserve unaffected context, rerun affected calculations and explain what changed. Reopen earlier answers without rewriting them.

[F017](features/F017-investigation-lifecycle.md) runs each saved version asynchronously in one Spring Boot instance. Start with two workers, four waiting slots and a 90-second deadline including queue time. [F018](features/F018-sql-correction.md) allows one correction per version, originally with two generations and two validated executions. [F019](features/F019-adaptive-investigation.md) shares that correction across three checks, up to five logical model calls, four validations and four executions within the same deadline. Keep intermediate query limits at 10,000 rows and 30 seconds. Send only compact synthetic summaries (10 rows, 8 columns, 4 KiB per check). For omitted results allow a narrower aggregate against the source within the remaining budget. Each generation permits four exponential retries of the same Gemini request on HTTP 5xx only, within the shared 15-second transport timeout. Keep overload failures in history. Stream private stage snapshots over SSE. Cancel outstanding work explicitly and preserve interrupted versions for manual Retry after restart.

Keep context bounded and isolated by conversation, including unanswered clarifications. Carry forward confirmed filters, measures and dates unless explicitly changed. Prevent stale replies from silently overwriting another turn. Stream useful stages and safe errors without private model reasoning. Disconnect leaves work running. Reconnect restores progress and saved results. Explicit cancellation stops outstanding work.

[F020](features/F020-evidence-backed-findings.md) uses the final investigation decision to select numeric cells from eligible summaries. Resolve values and period comparisons in Java, link to the saved cells and separate hypotheses and limitations. Preserve successful checks after an ordinary follow-up query failure and identify the unverified objective. Keep denials, cancellation, timeouts and infrastructure failures on the existing hard-stop path.

[F021](features/F021-conversational-reanalysis.md) uses application-managed PostgreSQL history. Resolve references across the complete preceding response, including individual rows, cells and chart points, before fresh analysis. Ask when the target is ambiguous. Bound additional model context to 8 KiB with cumulative analytical constraints, pending clarification, up to two recent analyst messages and up to three default verified findings. Select requested evidence from the saved version within that budget.

### R5 · Learn through a shared glossary

- Every analyst can search, add, edit and delete terms on a dedicated screen. A term and plain-language definition are sufficient for authoring. Show who last changed it and when. [F011](features/F011-shared-glossary.md) uses stable system-generated aliases, case-insensitive literal search across both fields, unique trimmed names ignoring case and version checks on edits and deletes.
- [F012](features/F012-definition-retrieval.md) matches complete term names, ignoring case and normalizing whitespace. Resolve model references against the request’s glossary snapshot. Return exact wording for definition questions without executing generated SQL. Include cited wording with table answers.
- After answering, offer to save reusable analyst-supplied corrections. Never propose model assumptions. Show the exact wording and any definition being replaced. Save only on confirmation. A one-off instruction stays local.
- Use the latest shared definitions automatically on every new analysis, including follow-ups. Apply the same definitions to both sides of a comparison. No approval prompt for a changed definition.
- **Every analysis response lists each term actually used and its definition, assumptions and limitations.** Preserve that wording with the answer. Treat shared text as business context with no authority to change execution or access rules.

Learning means reusing confirmed organizational context. Examples include fiscal years, valid order statuses, formulas and known data quality issues. Answer “What does that metric mean?” with the definition and source. Keep incidental filters out of saved terms. No personal glossary, administrator approval, silent learning from successful SQL or automatic retraining. Shared database access grants no permission to read another analyst's chat or send confidential data to an external provider. Minimize model inputs and use only synthetic data for live calls. The operator configures one backend Gemini credential for signed-in analysts. Visitors never supply a key. Gemini calls are enabled by default in the application. Use a dedicated `ModelGateway` with a Spring AI adapter. Use `gemini-3.5-flash-lite` for text output and `gemini-embedding-2` for embeddings. Keep automated tests and normal CI offline, with live evaluation run separately.

### R6 · Deliver the findings

- Produce a readable report from a completed analysis with findings, supporting tables or charts, assumptions, definitions and limitations.
- Let the owner download the PDF without rerunning the analysis. Owners can share the file manually outside InsightFlow.
- Export the original answer even after data or definitions change. A fresh analysis uses current data and knowledge. Generate a downloadable PDF Blob in the browser for the current, selected or all eligible responses on the visible conversation branch. Apply one set of optional section filters across the selection. By default preserve all response content, including every saved table row and available chart.

## 3. Agreed delivery order

The four development milestones are cumulative. Section 2 defines the required behavior. This table assigns the work to milestones, and section 6 covers the combined release rehearsal. Each milestone includes its own access checks, tests, failure handling and learning walkthrough. Use synthetic data throughout. The first complete release requires all four milestones. Apply section 4 engineering practices from the first relevant milestone.

| Milestone | Scope added | Demonstration | What to learn |
| --- | --- | --- | --- |
| 1. Ask and verify | Project foundation, R1 and R2, plus the first R3 workflow from chat through Spring AI, SQL validation and read-only execution to a dynamic table | Sign in, submit “Latest five orders”, inspect generated SQL and rows. Discover a new column automatically. Deny a write. Remove the user during a session. | Spring Security, service boundaries, JDBC, metadata, model integration and database permissions |
| 2. Explain and remember | R3 clarifications, assumptions, joins, calculations, charts and correctness checks, R4 private history and R5 shared knowledge | Explain the interpretation of “most ordered”, rank products, display a chart, save a definition from chat and edit it on the glossary screen. Reopen the answer privately. | Joins, aggregation, transactions, concurrent edits, retrieval and API contracts |
| 3. Investigate and revise | R3 bounded SQL correction and the rest of R4, including dependent queries, progress, cancellation, follow-ups and AI quality evaluation | Investigate the founder's question, adapt to findings, cancel a run, then revise a completed analysis and compare periods. | Spring AI orchestration, bounded concurrency, streaming, cancellation and evaluation |
| 4. Deliver and verify | R6 report generation and download, integrated failure and load tests, deployment and demo documentation | Download the PDF. Exercise failures, concurrent analysts and restart recovery. Reproduce the complete demo from a clean setup. | Durable work, idempotency, integration testing, deployment and performance diagnosis |

## 4. Engineering baseline

Start with one Spring Boot application organized by responsibility, one React and TypeScript client and PostgreSQL. Use Spring AI for model calls, Spring Security with an identity provider for sign-in, JDBC for analytics and transactional persistence for application records. Separate the application's write credentials from the analytics reader. For local development, [F004](features/F004-analytics-source-and-fixtures.md) uses one PostgreSQL container with separate application and analytics databases, restricted runtime roles and independent connection pools.

| Area | Starting point for feature discussions |
| --- | --- |
| Backend | Java, Maven, Spring Boot MVC, Spring AI, Spring Security, Spring Data JPA for application entities, Spring JDBC for analytics, Flyway migrations |
| UI | React, TypeScript and Apache ECharts. Full-screen workspace with independently scrolling private history and chat, report actions, shared glossary, user administration and system-aware light and dark themes |
| Boundaries | Versioned REST and SSE, consistent error responses, server-side ownership checks, typed model responses, versioned prompts and a replaceable model gateway |
| Delivery | Docker Compose for reproducible local demos, GitHub Actions CI, JUnit, Mockito, Testcontainers and browser tests |
| Operations | Actuator health checks, Micrometer, structured logs with correlation IDs, external secrets and bounded connection pools |

Keep the investigation in ordinary Java steps with explicit outcomes. Use HTTP for actions and server-sent events for progress. Persist run state so a browser disconnect does not lose work. Start with a bounded executor. A restart must leave interrupted runs visibly recoverable. The initial deployment shares process capacity across requests and background work, so test contention before increasing concurrency.

**Production practices start with the first applicable milestone.**

| Concern | Minimum evidence |
| --- | --- |
| Correctness | Compare returned values against independent SQL on fixed fixtures. Include duplicate-producing joins, refunds, missing data and date boundaries. Score correct answers separately from executable SQL. |
| Security and privacy | Test ownership through direct API requests, revoked sessions and malicious model output. Keep credentials, raw results and sensitive prompts out of logs. Establish which data the model provider may receive before using real company data. |
| Reliability | Bound model calls, query attempts, total time, queue depth and database connections. Verify repeated failures stop, denied operations receive no retry and cancellation releases resources. |
| Operability | Version migrations and configuration, automate builds and tests, expose health and record per-stage latency, failures, model usage and queue saturation. Document startup and interrupted work. Backup and restore are outside this portfolio release. |
| Scale | Run concurrent short lookups and long investigations. Record workload, hardware, model mode, throughput, p50/p95 latency, errors and pool usage. Set capacity targets from expected demand and observed results. |

Use deterministic model fixtures in CI, real PostgreSQL integration tests and browser tests across the full workflow. Evaluate live model quality separately with unseen questions. For each milestone, document the request path, one engineering trade-off, a reproducible failure experiment and an interview question.

**[F025 reliability and capacity](features/F025-reliability-and-capacity.md).** Target four active analysts on one backend. Use Gatling (Java) for HTTP and SSE and Playwright (TypeScript, Chromium) for browser workflows. Use a deterministic model stub with no live fallback. Collect Actuator and Micrometer metrics privately with Prometheus and visualize them in Grafana. Keep the benchmark stack optional for normal development. Use the five-scenario Quick mode for showcase verification and retain Full for longer repeated measurements.

**F024 frontend structure.** Follow the [frontend contributor guide](../frontend/README.md). Compose feature modules in the app layer. Keep one named component per file, isolate stateful hooks and API access, scope component styles and colocate focused tests. Check import boundaries with ESLint.

**F024 workspace.** Show the disabled new conversation screen to guests. Keep the header and follow-up composer accessible while scrolling. Pin last known backend connectivity above the account in the navigation drawer. Check once on startup and use browser events and API results while connected. Recover with manual retry or visible-tab probes after 5, 10, 20, 40 and then 60 seconds. Never automatically replay a submission. Load older history automatically. Search all of the active analyst’s saved question versions by case-insensitive substring and open the newest match per conversation in context. Offer highlighted formatted SQL and the original statement. Use monochrome light and dark themes with charcoal dark surfaces, neutral chart colours and distinct error and warning states. Request the Keycloak profile scope to display a name in the drawer. Use the account popover for email, ID, roles and sign-out. Keep names separate from authorization.

**Approved F002 identity design.** Use Keycloak OpenID Connect with Spring Security and a server-side session that expires after 30 idle minutes. Use a confidential Spring Boot BFF with S256 PKCE and Redis-backed Spring Session. Sign-out ends both application and Keycloak sessions. Require fresh login after expiry and fail closed on Redis outage. Bootstrap the first administrator from configuration. Store memberships and independent role grants in application PostgreSQL with Flyway and Spring Data JPA. See [F002](features/F002-identity-and-private-access.md) for identity binding and access checks.

**F003 baseline before F003.1.** Admit new analysts only. Reject active duplicates. Protect self and the bootstrap administrator from removal. Retain inactive memberships and issue a new ID on readmission. Bind sessions to the admitted ID so old sessions stay revoked.

**Approved F003.1 change.** [Open registration and admin role changes](features/F003.1-public-registration-and-admin-promotion.md) supersede the F002 verified email requirement and F003 manual enrollment across all deployments. Preserve identity binding, session revocation and independent role checks.

## 5. Good to have after the first release

| Capability | Introduce when |
| --- | --- |
| Optional plan review | Analysts want to revise an investigation before it runs. |
| Email delivery | An internal or enterprise deployment needs integrated report sharing. Revisit inbox verification then. |
| Share a chat link or send a report to teammates | Owners need controlled collaboration and revocation. |
| Scheduled reports and CSV export | Teams repeatedly request the same analysis or need raw results. |
| Table and column exclusions, later per-user scope | The source contains data outside the team's access or model disclosure policy. Exclude restricted data from discovery, execution and model input before connecting such a source. |
| Answer ratings and richer retrieval | Reviewed failures show missed definitions or recurring mistakes. |
| External AI tools or additional sources | A specific team needs another client or database. |

**Scale by evidence.** Start with shared glossary lookup and measure missed terms before adding search infrastructure. Add caching for measured repeated work, separate workers when exports delay interactive queries, and a broker or independent service when delivery volume, isolation or deployment needs justify operating one. Model training, multi-agent orchestration and multi-organization hosting are outside the initial scope.

### Engineering learning roadmap after the working version

The developer explicitly wants hands-on Redis caching, Kafka, gRPC and other production technologies **after all four milestones work**. Preserve this ambition even if a small demo runs comfortably on one machine. Introduce one change at a time with a reproducible workload, failure experiment and before/after comparison. These exercises have no fixed order or first-release dependency.

| Technology or topic | Practical exercise and evidence |
| --- | --- |
| Redis and Spring Cache | Cache schema or repeated reads. Verify invalidation after data or glossary changes, concurrent misses, isolation and cache outage fallback. |
| gRPC, Protobuf and microservices | Extract analytics behind a versioned contract. Authenticate calls, isolate credentials and propagate deadlines and cancellation. Compare local and remote results, denials and failures. |
| Kafka and Spring Kafka | Move slow report jobs to a worker. Exercise transactional outbox delivery, idempotent consumption, retries, dead letters and restart after upload. Keep interactive chat independent. Consider MinIO or S3 for artifacts. |
| Resilience4j and observability | Exercise rate limits and provider outages. Trace requests with OpenTelemetry, graph metrics with Prometheus and Grafana, and run k6 or Gatling under documented conditions. |
| Vector search and AI evaluation | Compare simple retrieval with pgvector, embeddings and hybrid text search. Measure recall, correctness, latency, tokens and cost across prompt and model versions. |
| MCP and tool calling | Expose scoped, typed capabilities to an external AI client. Verify the same permissions and execution limits. |
| Cloud and delivery automation | [F028](features/F028-aws-deployment.md) uses Terraform, Lightsail, Docker Compose and a free subdomain for the remaining AWS Free plan period. Test 2 GB locally first and tear down before expiry. |
| Advanced AI experiments | Revisit model fine-tuning or multi-agent workflows only for demonstrated quality gaps. Arbitrary Python execution and a general agent platform remain outside the product. |

Multi-organization isolation, audit workflows, viewer roles and formal approval/resumption are possible later exercises. They do not alter the single-company access model. Optional plan review lets the analyst revise the approach before execution and cannot override a denial.

## 6. Release rehearsal

**[F027 first use](features/F027-portfolio-dataset-and-guided-exploration.md).** Give visitors a short introduction to the synthetic business, clickable table names, four editable starter questions and curated follow-ups. Let analysts explore current columns and relationships, explanations, labeled seed examples and table-specific questions without losing a draft. Keep live metadata analyst-only. Never submit a suggestion automatically. Clarify missing event dates without silently substituting IDs or related dates. Use one deterministic analytics seed for the application, isolated integration tests, AI evaluation and load runs. Verify every featured starter successfully with live Gemini before release, separately from offline CI.

**[F027 schema](features/F027-portfolio-dataset-and-guided-exploration.md).** Use created_at for signup, catalog entry, order placement (formerly orders.placed_at), payment initiation and return requests. Record delivery separately. Omit generic update times and capture and settlement dates. Distinguish customer home region from order shipping region and current list price from historical unit price and whole-line discounts.

Seed fresh installations automatically. Require an explicit analytics-only rebuild for obsolete demo data, preserving application records.

**F027 lifecycle.** Each order has at most one payment attempt for the full discounted total. Exclude retries and split payments. Cancel only before capture. Completed orders are delivered and fully paid. Only completed orders can be returned, in full, and they remain completed. Returns are pending or settled. Only settled refunds reduce net revenue. See the [lifecycle and metric definitions](features/F027-portfolio-dataset-and-guided-exploration.md).

Use a versioned, reproducible seed of 25,000 orders, 2,000 customers and 100 products across six regions and eight categories from December 2024 through November 2026. Display the window and anchor relative analytics dates to its exclusive end. Keep operational clocks on real time. Include order items, payments and returns. Keep stable IDs, independent reference calculations and a documented clock. Use midnight on 1 December 2026 in Asia/Kolkata. Show exact dates. The examples below test generalization and are not hardcoded rules.

| Analyst question | Observable answer |
| --- | --- |
| Latest five orders | Up to five rows with a stable ordering, for example placement time then order ID descending. No glossary dependency. |
| Annual net revenue in Maharashtra for the last couple of years | Resolve calendar versus rolling years, display boundaries and reuse the revenue definition with annual grouping. |
| Average order value in Maharashtra for the last six months | Retrieve AOV or confirm a proposed calculation, eligible orders, refund handling, period and zero denominator. Offer to save a reusable definition. |
| Top five most ordered products in Maharashtra in the last year | Show the assumed measure and eligibility and flag units versus distinct orders. Join through items and regions, return ID, name and measure with deterministic ties. |

Include two reference cases. For monthly net revenue, aggregate captures and settled refunds separately per completed order before joining, subtract refunds and attribute to order month. Compare June–November 2026 with 2025. V2 November Maharashtra values are ₹481,851.80 and ₹613,261.90 respectively. V1 records retain historical results. For category unit return rate, divide settled returned units by purchased units for completed orders, omit zero denominators and rank unrounded rates descending then category ID ascending. These are fixture definitions, editable as business knowledge.

### End-to-end checks

1. Ask for the top five products in Maharashtra. Resolve units versus distinct orders. Change the state without restating the query. Check both rankings against independent calculations.
2. Give two datasets the same revenue decline. In one, order volume falls. In the other, order value falls. Verify that the next investigation and explanation differ. Withhold marketing data and check that causal claims are qualified.
3. Alice uses a ₹50,000 premium customer threshold. Bob changes it to ₹75,000. Alice's next comparison automatically uses ₹75,000 for both periods. Her original PDF retains ₹50,000. Bob cannot download it.
4. Interrupt the model, exceed the row limit, cancel a query and interrupt an investigation during restart. Verify explicit outcomes, no misleading success and a usable subsequent request.

Add unseen questions, direct definitions, one-off corrections, empty periods, ambiguous prompts, malicious instructions and duplicate-prone joins. Verify producer and consumer for streaming changes. Record expected actions and absence of execution on denials. Test live models separately and document dataset, sample size, prompts, model, retrieval settings, failures and timing. Grow toward 50–100 cases as coverage warrants. Publish only measured figures with conditions.

## 7. Working agreement and handoff

- **Decide only when relevant.** Choose the target load during F025. Do not inherit DataAgent's 1,000-row limit or ten attempts. InsightFlow specifies 10,000 rows and bounded correction.
- **Working agreement.** The developer owns scope, architecture, stack and manual acceptance. Codex records decisions, implements approved work, verifies it and teaches the implementation. Follow AGENTS.md for permanent feature records, explicit design approval before coding, manual acceptance before Done and one local Conventional Commit per accepted feature. Push only on request.
- **Portfolio handoff.** Maintain a clean-start README, architecture and sequence diagrams, API examples, a short demo, measured benchmarks and known limitations. Each feature needs setup, inputs, expected output, failure experiment, explanation, trade-off and interview question. Report passed, failed and skipped checks separately.

### F028 hosted demo usage limits

Public hosting allows five registration submissions per IP in a rolling hour. Admit 50 questions per analyst and 250 overall each day, including edits, replies and retries. Use five hosted workers and four waiting slots. Limit actual Gemini attempts including automatic retries to the configured project allowance (initially 3,000 daily). Keep saved work readable after exhaustion.
