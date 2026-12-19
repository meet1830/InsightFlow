# InsightFlow development progress

Read [REQUIREMENTS_2.0.md](REQUIREMENTS_2.0.md) and [ROADMAP.md](ROADMAP.md) before this tracker. Use the roadmap for scope and this file for status.

## Current state

| Item | Status |
| --- | --- |
| Current stage | Transition review before M1. No new roadmap feature has started. |
| Active discussion | [F011.0 Virtual analyst direction](features/F011.0-exploratory-analytics.md) — In discussion. Product direction agreed and feature roadmap drafted. |
| Pending manual acceptance | [F011 Conversation memory](features/F011-conversation-memory-and-follow-ups.md) — Awaiting manual testing. [Checklist](features/F011-conversation-memory-and-follow-ups.md#manual-acceptance). Live Gemini follow-ups remain unverified. |
| Pending decisions | Existing work to retain, adapt, remove or defer. Migration, cleanup and individual feature designs remain unapproved. |

**Next action.** Compare existing implementation, tests and saved data against R1–R6 and the roadmap. Discuss reuse, gaps, migration risks and regression checks before cleanup. Preserve pending F011 work. Start with the first unblocked M1 feature after the review.

## Backlog

| Milestone | Backlog IDs |
| --- | --- |
| [M1 Ask and verify](ROADMAP.md#m1--ask-and-verify) | F032, F033, F034, F035, F036, F037, F038, F039, F040, F041 |
| [M2 Explain and remember](ROADMAP.md#m2--explain-and-remember) | F042, F043, F044, F045, F046, F047 |
| [M3 Investigate and revise](ROADMAP.md#m3--investigate-and-revise) | F048, F049, F050, F051, F052, F053 |
| [M4 Deliver and verify](ROADMAP.md#m4--deliver-and-verify) | F054, F055, F056, F057 |

## Original project baseline

The following snapshot preserves the original technical decisions for comparison. Historical F012–F031 plans remain in [REQUIREMENTS.md](REQUIREMENTS.md). Their release order and service extraction dates do not govern M1–M4.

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

- When discussion begins, move the ID from its backlog row to **Active feature** in Current state and link its permanent record using a path relative to this file, such as `features/F001-project-foundation.md`.
- Update the status, pending decisions, blockers, manual verification and next action at each transition. Follow the workflow in `AGENTS.md`. Keep test results and detailed reasoning in the feature record.
- After explicit developer acceptance, move the link to **Done** under its milestone. Keep the file in place and identify the next unblocked feature.
