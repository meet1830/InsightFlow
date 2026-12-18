# InsightFlow development progress

## Current state

| Item | Status |
| --- | --- |
| Current release | V0.1 Core |
| Project setup | F001 accepted. Maven wrapper aligned. Both builds and the Compose smoke test pass locally. |
| Approved product and domain | InsightFlow — Indian e-commerce analytics |
| Agreed direction | Backend-focused Java full stack with Spring Boot and Spring AI |
| Backend baseline | Java 25, Spring Boot 4.2.0, Maven |
| Approved repository and backend | Monorepo, single V0.1 Maven module, feature packages with explicit Java APIs, ArchUnit checks and selective ports and adapters |
| Approved frontend | React, TypeScript, Vite, Tailwind CSS and shadcn/ui. F008 adds Apache ECharts, TanStack Query, native EventSource and React local state. |
| Approved local setup | Native Spring Boot and Vite for development. Docker, Docker Compose and Nginx for demos and smoke tests from F001. |
| Approved layout | `backend/insightflow-app/` and `frontend/`. Add `backend/analytics-service/` in F031 and `backend/reporting-worker/` in F019. |
| Approved architecture | V0.1 modular monolith with local analytics. Extract the Analytics Service using gRPC and Protobuf in V0.2 after F013 and before F014. |
| Approved AI integration | Spring AI 2.1.0 with Gemini 3.5 Flash-Lite behind an internal gateway. Live access is opt-in. |
| Approved data access | Spring Data JPA for application entities and Spring JDBC for analytics execution and result batches. |
| Approved streaming | REST + SSE with independent asynchronous execution and explicit cancellation. Disconnecting leaves execution running. |
| Approved database layout | Two PostgreSQL databases on one local server with separate credentials. Application history and batches stay separate from the read-only analytics source. |
| Active feature | None |
| Pending manual verification | None |
| Blockers and technical debt | R6 resolved in F008. Single-instance recovery and the lazy chart bundle size are documented in the feature record. |

**Next action.** The developer will push F010, open a PR and merge into `main`. After merge, update local `main`, branch for F011 and discuss conversation memory and follow-ups.

## Pending decisions

Discuss context limits and follow-up resolution in F011. Defer RPC contracts and service authentication to F031.

## Backlog

### V0.1 Core

[Release goal](REQUIREMENTS.md#3-v01-core) — Demonstrate a secure question-to-chart workflow with verifiable answers.

- F011 Conversation memory and follow-ups
- F012 Answer feedback and baseline AI evaluation
- F013 MVP integration, setup guide and demo

### V0.2 Essential

[Release goal](REQUIREMENTS.md#4-v02-essential) — Demonstrate isolation, reliable reporting and recovery from failures.

- F031 Analytics Service extraction using gRPC and Protobuf (first in V0.2, existing IDs preserved)
- F014 Redis caching and invalidation
- F015 Rate limiting and resilience
- F016 Tenant isolation and audit history
- F017 Human approval and workflow resumption
- F018 Saved reports and exports
- F019 Kafka reporting worker
- F020 Scheduling, transactional outbox and idempotent delivery
- F021 Observability and dashboards
- F022 Load testing and performance improvements

### V1.0 Great to have

[Release goal](REQUIREMENTS.md#5-v10-great-to-have) — Demonstrate external AI integrations, measurable quality improvements and deployment.

- F023 MCP server
- F024 Scoped AI tool calling
- F025 Hybrid retrieval
- F026 AI regression testing
- F027 Cost and model comparison
- F028 Cloud deployment
- F029 Delivery automation and orchestration assessment
- F030 Portfolio documentation, benchmarks and demo video

## Done

### V0.1 Core

- [F001 Project foundation](features/F001-project-foundation.md) — Accepted on 2026-12-15 after manual testing.
- [F002 Authentication and authorization](features/F002-authentication-authorization.md) — Accepted on 2026-12-16 after manual testing.
- [F003 Synthetic analytics dataset and reference calculations](features/F003-synthetic-analytics-dataset.md) — Accepted on 2026-12-16 after manual verification of F003 and the cleanup.
- [F004 Database connectivity and schema discovery](features/F004-database-connectivity-schema-discovery.md) — Accepted on 2026-12-17 after manual testing and R1–R5 regressions.
- [F005 Spring AI integration](features/F005-spring-ai-integration.md) — Accepted on 2026-12-17 after automated and live Gemini verification.
- [F006 Structured query planning](features/F006-structured-query-planning.md) — Accepted on 2026-12-17 after offline checks and live Gemini verification.
- [F007 Query validation and read-only execution](features/F007-query-validation-and-read-only-execution.md) — Accepted on 2026-12-18. All 60 backend and 8 PostgreSQL integration tests passed.
- [F008 Analytics workspace, streaming and charts](features/F008-analytics-workspace-streaming-and-charts.md) — Accepted on 2026-12-18.
- [F009 Schema-aware query planning](features/F009-schema-rag.md) — Accepted on 2026-12-18.
- [F010 Business knowledge RAG with pgvector](features/F010-business-knowledge-rag.md) — Accepted on 2026-12-18.

## Tracker maintenance

- When discussion begins, move the backlog entry to **Active feature** and link its permanent record using a path relative to this file, such as `features/F001-project-foundation.md`.
- Update the status, pending decisions, blockers, manual verification and next action at each transition. Follow the workflow in `AGENTS.md`. Keep test results and detailed reasoning in the feature record.
- After explicit developer acceptance, move the link to **Done** under its release. Keep the file in place and identify the next unblocked feature.
