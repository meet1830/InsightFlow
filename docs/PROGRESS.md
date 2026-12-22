# InsightFlow development progress

Read [Requirements](REQUIREMENTS.md) and the [roadmap](ROADMAP.md) before this tracker. The roadmap defines scope and dependencies. This file records status and the next action.

## Current state

| Item | Status |
| --- | --- |
| Milestone | M1 · Ask and verify |
| Completed | F001 Project foundation, F002 Identity and private access, F003 Team administration, F003.1 Public registration and administrator promotion, F004 Analytics source and fixtures, F005 Schema discovery, F006 Model integration, F007 SQL generation, F008 SQL validation, F009 Bounded execution |
| Next feature | F010 Question workspace · Backlog |
| Pending decisions | None |
| Pending manual testing | None |
| Blockers | None known |

**Next action.** The developer will push and merge F009 into main. When requested, discuss F010 Question workspace before implementation.

## Backlog

| Milestone | Features |
| --- | --- |
| [M1 Ask and verify](ROADMAP.md#m1--ask-and-verify) | F010 |
| [M2 Explain and remember](ROADMAP.md#m2--explain-and-remember) | F011, F012, F013, F014, F015, F016 |
| [M3 Investigate and revise](ROADMAP.md#m3--investigate-and-revise) | F017, F018, F019, F020, F021, F022 |
| [M4 Deliver and verify](ROADMAP.md#m4--deliver-and-verify) | F023, F024, F025, F026 |

## Done

### M1 · Ask and verify

- [F001 Project foundation](features/F001-project-foundation.md) — Manually accepted on 2026-12-15. Spring Boot and React health checks, local builds, CI configuration and Compose smoke test.
- [F002 Identity and private access](features/F002-identity-and-private-access.md) — Accepted on 2026-12-19. Keycloak login and logout, Redis sessions and independent role checks.
- [F003 Team administration](features/F003-team-administration.md) — Accepted on 2026-12-20. Team list, analyst admission and session revocation.
- [F003.1 Public registration and administrator promotion](features/F003.1-public-registration-and-admin-promotion.md) — Accepted on 2026-12-20. Open signup, automatic analyst access, protected administrator role changes and persistent revocation.
- [F004 Analytics source and fixtures](features/F004-analytics-source-and-fixtures.md) — Accepted on 2026-12-21. Isolated analytics database, read-only JDBC access and reproducible fixtures.
- [F005 Schema discovery](features/F005-schema-discovery.md) — Accepted on 2026-12-21. Analyst-only PostgreSQL metadata snapshots refreshed on every call.
- [F006 Model integration](features/F006-model-integration.md) — Accepted on 2026-12-21. Typed Spring AI gateway for Gemini with bounded calls and offline fixtures.
- [F007 SQL generation](features/F007-sql-generation.md) — Accepted on 2026-12-21. Analyst-only generation of unvalidated SQL candidates with typed parameters or a clarification.
- [F008 SQL validation](features/F008-sql-validation.md) — Accepted on 2026-12-21. JSqlParser safety checks and PostgreSQL Parse/Describe validate analytical queries without executing them.
- [F009 Bounded execution](features/F009-bounded-execution.md) — Accepted on 2026-12-22. Read-only execution with a 30-second statement timeout, typed results and truncation detection at 10,000 rows.

## Tracker maintenance

Move a feature from Backlog to Current state when discussion starts and link its permanent record. Update the stage, decisions, blockers, manual checklist and next action at every transition. After explicit acceptance move its link to Done under the milestone and identify the next unblocked feature.
