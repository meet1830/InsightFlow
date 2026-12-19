# InsightFlow — Product and engineering requirements

**Product name:** InsightFlow · **Product:** Conversational business intelligence · **First milestone:** A working question-to-chart demo

InsightFlow is an internal virtual data analyst for an Indian e-commerce company. Given a decision and business context, it independently investigates relevant leads using generated read-only SQL, asks about consequential ambiguity, and presents verifiable findings. Assumptions and limitations must be visible. Recommendations are optional. Users can revise the analysis conversationally and remain responsible for the final report.

### Confirmed product direction from F011.0

The [product decisions](features/F011.0-exploratory-analytics.md#product-direction) take precedence over conflicting earlier descriptions below. The numbered features still document the original plan and existing implementation pending a separate roadmap review.

- All analysts can discover and query the entire analytics source, including new columns without manual registration. Minimize schema-specific code. Use a 30-second timeout and at most 10,000 returned rows per query. Keep application data separate.
- Administration grants only user listing, addition by email and removal. Removed users lose access including active sessions. Analysis requires the analyst role. Analysts alone cannot list users.
- From the first complete version, analysts can confirm reusable knowledge in chat and search, add, edit and delete shared terms on a glossary screen. Every new analysis, including follow-ups, automatically uses the latest definitions without prompting about revisions. Each response lists all applied terms and their definitions alongside assumptions and limitations.
- Conversations and reports are private to their owner. Analysts can download a generated report and send it to their own email. Existing answers and their exports retain the definitions used when generated.
- Future options include plan review, chat sharing by link, team report delivery and administrator controls to exclude tables or columns from analysis and all model inputs.

## 1. What has been agreed

We are building an independent, backend-focused Java full-stack application from scratch. [DataAgent](https://github.com/spring-ai-alibaba/DataAgent) is the reference for behavior and implementation lessons. Keep it in a separate, read-only sibling checkout when available. The new project owns its code, dependencies, design and Git history.

The project serves three goals, in priority order when scope threatens delivery.

1. **Reach a credible demo early.** Start applying for senior AI-enabled Java full-stack roles in India once V0.1 works end to end. The application should be useful before Kafka, MCP or cloud deployment arrives.
2. **Demonstrate senior engineering judgment.** Use Spring Boot and Spring AI to solve a concrete business problem. Show how access control, correctness, cost, failures and scale affect the design. Backend depth takes priority over extra screens and integrations.
3. **Learn enough to defend the implementation.** The developer makes architecture decisions, manually tests features and should be able to explain the trade-offs. Codex proposes designs, implements approved work, writes and runs tests, reviews changes and prepares the learning and acceptance handoff.

### How to interpret this document

- **Release requirements** describe the intended behavior and scope of each stage. The feature IDs below preserve the agreed planning sequence. They do not indicate completion or authorization to start coding.
- **Design recommendations** are the starting positions from our discussions. The developer approves concrete technologies, interfaces and policies when a feature needs them. Examples such as revenue definitions and data volumes are illustrative.
- **Deferred** capabilities have a plausible future use but no commitment in these releases. **Excluded** work requires an explicit change of scope.
- For onboarding, read this document once. For feature work, use the feature ID in [Core](#3-v01-core), [Essential](#4-v02-essential) or [Great to have](#5-v10-great-to-have), then consult the relevant [design choices](#6-recommended-system-design), [verification guidance](#7-verification-and-portfolio-evidence) and approved feature record.

The developer approved a modular monolith for V0.1 and extraction of the Analytics Service using gRPC and Protocol Buffers (Protobuf) at the start of V0.2. F031 follows F013 and precedes F014 to preserve existing feature IDs.

## 2. Product and demonstration scenario

The approved domain is Indian e-commerce analytics. It gives us realistic joins, date filters, ambiguous business terms, regional access restrictions and enough volume to measure query performance without using private customer data.

Start with reproducible synthetic customers, products, categories, orders, order items, payments, returns and regions. Add sellers, inventory, warehouses or shipments when a supported question needs them. For performance experiments, consider 100,000–1 million orders across two or three years. Keep a small deterministic dataset for correctness tests.

### The demonstration we want to give

| User action | Observable behavior |
| --- | --- |
| Ask “What was monthly net revenue in Maharashtra for the last six completed months?” | Show progress, a monthly trend, a result table, the definition of net revenue, permitted SQL and a short summary grounded in the returned numbers. |
| Ask “Compare that with the same period last year.” | Preserve the metric, region and monthly grouping. Show both periods and make the dates visible. |
| Ask “Which five categories had the highest return rate?” | Use the approved return-rate definition and ranking. Clarify any required period or scope that cannot be resolved from context. |
| Ask for an unavailable metric or restricted customer details | Explain the limitation without guessing values, exposing restricted metadata or executing an unauthorized query. |
| Save the analysis and schedule it for Monday mornings in V0.2 | Show the schedule, job status and authorized download. If review is required, show a pending request before execution. |
| Request the same metric from an external AI client in V1.0 | Apply the same definitions, permissions and execution limits as the application. |

### Roles and interface

The proposed access model starts with protected analyst and administration capabilities. Report-specific permissions arrive with reporting. Enforce access on the server even when the UI hides an action.

| Role | Intended access |
| --- | --- |
| Viewer | Open reports shared within their authorization scope. No ad hoc queries or scheduling. |
| Analyst | Analyze data, manage shared terms, inspect sources, revisit private conversations and download or email their own reports. |
| Administrator | List, add and remove users. Analysis requires a separate analyst role. |

Keep the frontend focused on six screens, introduced when useful. **Sign-in** opens the **analytics workspace**, the main demo screen. Put history beside the conversation and expose chart, table, SQL and sources as views of one answer. **Knowledge** manages definitions and indexing. **Reports** manages schedules, status and downloads. **Approvals** shows the requester, scope, reason and proposed query. **Administration** manages user access. A seed script or protected API can support early administration before a dedicated screen is justified.

## 3. V0.1 Core

**Outcome:** A reviewer can start the application, sign in and reproduce an authorized analysis from question to chart. Every feature below contributes to that path or establishes evidence that it works.

### F001–F004 · Foundation, identity and data

- **F001 Project foundation.** Establish the independent repository, backend and frontend builds, local infrastructure, configuration, CI and health checks. Include consistent error responses, structured logs, basic metrics and automated testing from the start. Define the analytics package boundary for later extraction.
- **F002 Authentication and authorization.** Support sign-in and sign-out, protected routes and server-side role and ownership checks. A user must not retrieve another user's conversation by changing an identifier. Full multi-organization isolation comes in F016.
- **F003 Analytics dataset.** Version the schema, seeding steps and reference calculations. Include known examples of refunds, empty periods and joins where counting an order twice would change the answer.
- **F004 Connectivity and discovery.** Connect to one analytics source with restricted credentials. Discover approved tables, columns, descriptions, keys and relationships. Support refreshing metadata after schema changes. Keep application writes separate from analytics access.

### F005–F007 · From a question to a safe result

During F004–F007, keep schema discovery and execution behind an in-process Java API. Pass structured plans and authorization context through that API. Keep analytics credentials, database access, validation and SQL generation inside the analytics module.

**F005 Spring AI integration.** Start with one configured model provider. Use versioned prompts, typed model responses and a provider boundary that can be simulated in tests. Capture duration, usage when available and failure category. Model output and retrieved text are untrusted inputs. Neither can grant permission or change execution policy.

**F006 Query planning.** The preferred approach is for the model to describe an analysis and for Java to produce SQL. A plan identifies intent, metrics, dimensions, approved filters, date range, grouping, ordering, result limit, chart suggestion and whether clarification is needed. Restrict the initial vocabulary to common aggregates, approved joins, filters, grouping, sorting and top-N queries.

For the first demo question the plan should identify net revenue as the metric, month as the grouping, Maharashtra as a filter and six completed months as the time window. Java resolves the approved calculation and date bounds. A chart suggestion has no authority over the query. This design makes the supported operations and their tests explicit.

F006 starts with monthly net revenue trends and top-N category return rates. Ask for missing required values, including the period. Show analysts any assumptions and their actual values alongside clarifications and answers, including default scope and resolved dates when applicable. F006 carries this information in the response, F008 displays it and F011 identifies values carried forward from context.

**F007 Validation and execution.** Validate structure, supported operations, current permissions, allowed joins, identifiers and complexity before contacting the analytics database. Map names to application-owned definitions and bind filter values as parameters. Use a read-only account, query timeout and request-derived row limit. Accept positive top N and valid periods within supported numeric and date types. Stream bounded batches without fixed business caps. Never offer an unrestricted SQL execution endpoint. In V0.1 all analysts share a server-configured scope covering Maharashtra and Karnataka. Resolve that scope at execution and apply it even when the question omits a state.

| Condition | Required behavior |
| --- | --- |
| Ambiguous metric, date or missing business definition | Ask a focused clarification or explain what is missing. Do not invent a definition. |
| Malformed but correctable output | Allow bounded correction, revalidate the entire plan and stop when the same failure recurs. F006 permits one extra call for an otherwise valid draft wrapped in a Markdown JSON fence. |
| Forbidden data or operation | Deny before execution. Never retry through another tool or seek approval to bypass the restriction. |
| Empty result | Display an empty state. A missing row does not establish a numeric zero. |
| Timeout, cancellation or provider failure | End with a clear status, preserve useful history and avoid presenting incomplete work as a successful answer. |

### F008–F011 · Workspace, retrieval and conversation

- **F008 Analytics workspace.** Stream useful stage updates such as retrieving definitions, validating and executing. Associate events with an analysis and conversation. Display the result, units, filters, chart, SQL and sources where permitted. Keep private model reasoning out of responses. Support cancellation and recovery of saved history after refresh.
- **F009 Schema-aware query planning.** Supply the entire authorized schema from one current catalog snapshot, including approved descriptions, columns and relationships. Keep Java in charge of validation and execution. Revisit schema retrieval when scale, quality, cost or latency measurements justify it.
- **F010 Business RAG.** Answer “What does this metric mean here?” Maintain versioned definitions with source references. For example, an active customer might have a completed order in the past 90 days. A revenue definition must specify how refunds are treated. Retrieve relevant entries, identify the definition used and keep the calculation consistent with it. Approve exact formulas with the dataset.
- **F011 Conversation memory.** Persist user-owned history and use bounded context for follow-ups. Carry forward relevant filters and metrics, respect explicit changes and isolate parallel conversations. Recheck access on every request.

For the first working slice, use a small approved schema and metric catalog. F009 supplies full schema context and F010 introduces pgvector for business knowledge. This lets us measure the effect of retrieval against a baseline and keeps the first query independent of vector indexing.

### F012–F013 · Evaluation and demo

**F012** captures user feedback linked to the answer and establishes the repeatable evaluation suite in section 7. **F013** integrates the user journey, documents setup and verifies the demo from a clean environment.

**Release check:** Demonstrate the first question, follow-up, clarification, denied request and empty result. Show how the returned values match trusted queries and how to run tests without a paid model call. Document which credentials are needed for the live demo.

## 4. V0.2 Essential

**Outcome:** Demonstrate how the application handles multiple organizations, external dependency failures and work that outlives an HTTP request.

| Feature | Required behavior and purpose |
| --- | --- |
| F031 Analytics Service extraction | Deploy analytics independently. Replace local calls with versioned gRPC and Protobuf contracts for schema discovery and structured query execution. Authenticate callers, verify delegated user scope and independently enforce F007. Keep analytics credentials exclusively in the service. Propagate deadlines and cancellation and surface failures without falling back to direct database access. |
| F014 Redis caching | Cache schema metadata, retrieval or repeated query results where measurements justify it. Scope results by effective permissions, source, normalized query and data version. Define expiry, invalidation and behavior during cache outages. Address concurrent cache misses. |
| F015 Resilience | Limit per-user requests, model concurrency, token consumption and total request time. Retry transient failures within a deadline. Bound resource use when the provider is slow or unavailable. |
| F016 Isolation and audit | Demonstrate two synthetic organizations. Enforce tenant scope across retrieval, queries, conversations, cache keys, jobs and downloads. Audit sensitive actions without logging secrets or private results. Verify isolation before sharing cached data across tenants. |
| F017 Human approval | Pause otherwise permitted operations such as large exports or unusually broad date ranges. Persist the reviewed plan, requester, reason, decision and reviewer. Prevent concurrent decisions from executing twice. Rejecting ends the request. Recheck access on resume and require new review for a changed plan. |
| F018 Saved reports and exports | Let an analyst save and rerun an analysis, inspect status and download an authorized CSV or PDF. Decide whether a saved report represents a snapshot or a refreshable definition before implementing scheduling. |
| F019 Kafka reporting | Dispatch slow exports to a worker. Run report queries through the same Analytics Service. Return a job identifier promptly and expose status independently of the chat stream. Keep interactive questions off the reporting queue. |
| F020 Scheduling and delivery | Use one job path for scheduled and manual runs. Persist the job and outbox event atomically. Support idempotent consumption, bounded retries and dead-letter handling. Define timezone and duplicate-run behavior. |
| F021 Observability | Trace retrieval, model calls, validation, database execution and reporting. Correlate logs, traces and job IDs. Dashboard request latency, errors, JVM and pool utilization, cache hits, consumer lag, model usage and validation failures. |
| F022 Performance | Measure representative concurrent requests, slow queries and cache behavior. Compare indexing, caching and worker scaling under documented conditions. Record bottlenecks and remaining limitations. |

**Release check:** Compare local and remote results and denials on the same F003 fixtures. Test contract compatibility, missing or invalid identity, cancellation, deadline expiry and service unavailability. Verify unrelated backend operations remain available. Review and reject one request, approve another and show the audit trail. Demonstrate tenant isolation, a cache outage and a model timeout. Stop Kafka and recover a pending job. Restart the worker after upload but before acknowledgement and verify one visible report. Publish measured results.

## 5. V1.0 Great to have

**Outcome:** Expose reusable analytics capabilities, measure AI quality and demonstrate deployment. These enhancements should not delay the first two releases.

- **F023 MCP server.** Expose a small set of authenticated Model Context Protocol tools. Candidates include `list_available_metrics`, `search_business_glossary`, `get_schema_context`, `run_analytics_query` and `get_saved_report`. Reuse the same application services, access checks and approval policies as the UI.
- **F024 Tool calling.** Let an AI client discover and invoke bounded capabilities using typed inputs and outputs. Demonstrate tool selection, invalid arguments, denied access and recovery without unrestricted database access.
- **F025 Hybrid retrieval.** Compare vector similarity with a combination of vector and full-text search for exact identifiers, abbreviations and product names. Tune retrieval count and similarity thresholds. Consider reranking only when evaluation shows a useful gain.
- **F026 AI regression testing.** Expand the benchmark, retain results by prompt and model version and identify regressions before adopting changes.
- **F027 Cost and model comparison.** Run equivalent cases across selected models. Compare correctness, latency, tokens and estimated cost per question. A benchmark comparison does not require multi-provider routing in production.
- **F028 Cloud deployment.** Deploy a reproducible environment with managed secrets, synthetic data and documented setup and teardown.
- **F029 Delivery automation.** Automate build, verification and deployment. Evaluate container orchestration against a concrete scaling or operational need.
- **F030 Portfolio package.** Provide a concise README, architecture and sequence diagrams, API documentation, benchmark conditions and results, dashboard screenshots and a short demo video.

**Release check:** Show the same authorized analysis and denied request through the application and an external client. Reproduce a quality comparison and a deployed demo. State which capabilities were actually implemented.

## 6. Recommended system design

Start with a Spring Boot modular monolith. A single deployment keeps transactions, debugging and local setup manageable. Organize Java packages by responsibility and verify boundaries. In V0.2, extract analytics first to isolate credentials and manage query resources independently. This introduces network failures and contract maintenance after the core demo works. The Kafka reporting worker follows in F019.

```text
Browser ── REST + SSE ──> Spring Boot application <── MCP client (V1.0)
                           ├── Identity and authorization
                           ├── Conversations and orchestration ──> Spring AI ──> model
                           ├── Knowledge ──> schema and business indexes
                           ├── Analytics API ──> local module (V0.1) or gRPC service (V0.2)
                           └── Reports and audit ──> application database + outbox
                                                               │ V0.2
                                            outbox publisher ──> Kafka
                                                                  │
                                                            report worker
                                                                  │
                                                            export storage
```

Use a Java orchestrator with typed steps, explicit state and per-stage timings. Combine intent recognition and query enhancement into planning. Keep retrieval, validation and execution independently testable. F008 approved REST for resource operations and explicit cancellation, with server-sent events for one-way progress. Run analyses asynchronously and persist status independently of the streaming connection. A disconnect leaves the analysis running.

### Technology decisions to take into feature discussions

| Decision point | Recommendation and rationale |
| --- | --- |
| F001 foundation | The generated backend uses Java 25, Spring Boot 4.2.0 and Maven with Spring MVC, Validation and Actuator. Use GitHub Actions for backend and frontend verification and a Compose smoke test. Version business APIs under `/api/v1` and use Problem Details for errors. Revisit OpenAPI with application endpoints. The approved monorepo groups backend applications under `backend/` alongside a root-level `frontend/`. V0.1 uses one Maven module in `backend/insightflow-app/`, packages by business capability, explicit Java APIs and ArchUnit boundary checks. Use ports and adapters where useful. Evaluate virtual threads against measured blocking workloads. |
| F001 local setup | The approved setup uses native Spring Boot and Vite for development, with Docker Compose for dependencies as needed. From F001, multi-stage Docker builds and Nginx provide a reproducible full-stack demo through a single web entry point. |
| F001 frontend | The approved frontend uses React, TypeScript, Vite, Tailwind CSS and shadcn/ui. F008 approved Apache ECharts for charts, TanStack Query for server state, native EventSource for SSE and React local state for workspace interactions. |
| F002 identity | Approved Spring Security BFF with Keycloak, OIDC authorization code flow with PKCE, server-side sessions, CSRF protection, independent roles and service-level ownership checks. |
| F003–F004 data | Approved one root Compose file with isolated analytics networking and credentials. Use PostgreSQL and Flyway for the [fixed eight-table analytics fixture and metric definitions](features/F003-synthetic-analytics-dataset.md). Add tables through new migrations. F004 uses Spring JdbcClient with a dedicated HikariCP pool, restricted PostgreSQL grants and an application allowlist. Discover PostgreSQL catalog metadata on first use and support admin refresh of an in-memory snapshot. F008 approves Spring Data JPA for application entities and Spring JDBC for analytics execution and result batches. F008 approved two logical databases on one local PostgreSQL server with separate credentials. Application history and result batches remain application-owned after F031. The Analytics Service reads the source database with restricted credentials. |
| F005–F007 AI and SQL | Use the approved internal `ModelGateway` interface with a `SpringAiModelGateway` adapter around Spring AI `ChatClient` for versioned prompts and typed responses. Approved Google Gemini Developer API with `gemini-3.5-flash-lite` for chat using the existing free plan. Use Spring JDBC with fixed, parameterized queries for the two F006 analysis shapes. |
| F009–F011 retrieval | F010 uses Git-managed definitions, Spring AI with `gemini-embedding-001`, and Spring JDBC for exact pgvector search in the application database. Fall back to the approved glossary during embedding outages. Support cited standalone definitions and preserve source revisions with answers. F011 uses PostgreSQL turn history with one active analysis per conversation. Java supplies the last authorized completed or empty plan’s structured fields and at most one pending clarification to the planner. Resolve monthly net revenue comparisons by validating and running both periods. F009 uses full-schema prompting without embeddings. Keep schema and glossary retrieval independently measurable. |
| F014–F022 operations | Spring Cache with Redis, Resilience4j, Spring Kafka, MinIO or S3 and OpenTelemetry with Prometheus and Grafana. Build on SLF4J, Logback, Actuator and Micrometer introduced in Core. |
| F028–F029 cloud | Consider AWS and Terraform. Choose the simplest deployment that demonstrates the intended operational skills. Kubernetes remains optional. |

### What to inherit, simplify or leave out

| DataAgent capability | Direction |
| --- | --- |
| Schema discovery, knowledge retrieval, SQL analysis, history, streaming, visualization and feedback | Retain the user-facing behavior. Implement independent APIs, prompts, tests and UI. |
| Large planning graph, semantic checks, repair loops and human feedback | Simplify to the explicit workflow above, validated plans, bounded correction and persisted review. Keep user ratings separate from authority to execute. |
| Multiple databases, model providers and vector stores | Defer broad support. Keep database dialect and metadata access isolated. Keep provider configuration outside business logic. |
| Advanced document ingestion, configurable agents, prompt editors and dashboard builders | Defer. Start with curated definitions, versioned prompts and a structured chart contract. Avoid building a generic platform upfront. |
| Python generation and sandbox execution, arbitrary data science workflows and autonomous multi-agent planning | Exclude from all three releases. These add significant operational complexity outside the intended Java analytics use case. |

## 7. Verification and portfolio evidence

Every feature should cover its success path, meaningful failures and permission boundaries. Keep the default CI suite deterministic. Run real model calls separately with explicit configuration and record the conditions.

| Layer | Evidence to produce |
| --- | --- |
| Java and HTTP | Unit tests for plans, permissions and calculations. Controller tests for validation, error responses and streaming. Candidates include JUnit, Mockito, MockMvc and Spring Security Test. |
| Integration | Real migrations and queries with Testcontainers. Add pgvector, Redis and Kafka tests as introduced. Simulate invalid model output, timeouts and retries with fixtures or WireMock. |
| UI and manual testing | Component tests and browser journeys with tools such as Vitest and Playwright. Provide exact setup, actions and expected results for developer acceptance. |
| AI quality | Start with representative cases and grow toward 50–100. Include correct aggregates, joins, filters, follow-ups, glossary terms, empty sets, ambiguity, unsupported questions and access denials. |
| Performance | Use k6 or Gatling where useful. Report hardware, data volume, concurrency, cache state, model or stub, throughput, errors and P50/P95 latency. Separate database and model timings. |

For answerable questions, compare result sets with trusted reference calculations on fixed data. Different SQL strings can produce the same correct answer. For ambiguous or restricted questions, score the expected action and verify that no unauthorized execution occurred. Track execution success separately from result correctness.

Compare full-schema prompting with the F006 vocabulary baseline and measure the effect of business definitions, hybrid retrieval and prompt revisions. Record dataset, prompt, model and index versions. Measure retrieval recall, correction success, time to first token, total latency, token usage and estimated cost. Report sample sizes and failure cases. Use only measured outcomes in resume claims.

## 8. How decisions and progress are maintained

Keep four initial documents. This file owns long-term intent and release scope. `DATAAGENT_REFERENCE.md` records reverse-engineering findings and source locations. `AGENTS.md` defines how Codex works and which files to read. `PROGRESS.md` tracks the current feature, pending decisions, backlog, manual verification and Done links.

1. Pick one feature. Create its permanent `docs/features/Fxxx-name.md` when discussion starts. Check related accepted decisions before reopening a question.
2. Document requirements, alternatives, trade-offs, the developer's decision and testable acceptance criteria. Resolve only decisions needed for the feature. Wait for design approval before implementation.
3. Codex handles routine implementation choices, automated checks, fixes and documentation. Bring new architectural trade-offs back to the developer. Record actual verification results and limitations.
4. Provide manual test steps, expected outcomes, failure experiments and short interview notes explaining how the feature works. Keep the status awaiting manual testing until the developer confirms acceptance.
5. Link the same feature file from Done. Update this document if scope or system direction changes. Keep detailed contracts and historical reasoning in the feature record so future sessions can resume without rereading the original chat.
