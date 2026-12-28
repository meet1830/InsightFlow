# InsightFlow development progress

Read [Requirements](REQUIREMENTS.md) and the [roadmap](ROADMAP.md) before this tracker. The roadmap defines scope and dependencies. This file records status and the next action.

## Current state

| Item | Status |
| --- | --- |
| Milestone | M4 · Deliver and verify · Complete |
| Completed | M1 · Ask and verify (F001–F010, including F003.1), M2 · Explain and remember (F011–F016) and M3 · Investigate and revise (F017–F022), plus F023–F027 in M4 |
| Active feature | [F028 AWS portfolio deployment](features/F028-aws-deployment.md) · Awaiting manual testing · Post-release |
| Pending decisions | None. Main push, GHCR and conditional $12/month Sydney apply approved. Tear down by 30 April 2027 or earlier if credits run low. |
| Pending manual testing | [F028 checklist](features/F028-aws-deployment.md#manual-checklist) and explicit acceptance |
| Blockers | Confirm email receipt before removing the 1% test notification. Cost Explorer has no Lightsail line yet. |

**Next action.** Review [F028 verification](features/F028-aws-deployment.md#live-verification-and-recovery--2026-12-28). [InsightFlow](https://insight-flow.duckdns.org/) runs cf351b5 after verified reboot, rollback and return to stable. Four of five simultaneous live investigations succeeded. Follow-up and isolation passed. Confirm the budget email and remove the temporary alert, then check posted costs. Preserve operator backups, the separate key and Terraform state. Reminder scheduled for 23 April 2027. The developer excluded scripted demo mode. The [post-release ideas](REQUIREMENTS.md#5-good-to-have-after-the-first-release) remain optional. Live Gemini quality gaps are recorded in [F027](features/F027-portfolio-dataset-and-guided-exploration.md#verification--2026-12-27).

**CI maintenance · 2026-12-26.** [F024](features/F024-email-delivery.md) now cancels pending conversation requests during unmount. Frontend verification passed locally. The developer confirmed CI passed and merged the fix.

**Scope change · 2026-12-25.** The developer reassigned F024. Email remains deferred for a future internal or enterprise deployment.

**Retention follow-up.** F011 still physically deletes glossary terms. Plan logical removal separately to meet the database retention decision. Keep removed terms out of search and model retrieval.

**CI maintenance · 2026-12-22.** On `fix/postgres-test-readiness`, the shared PostgreSQL test container waits up to 60 seconds for a successful TCP query before Flyway starts. Local `./mvnw -B -ntp verify` passed 161 tests. Two fresh `./mvnw -o -B -ntp -Dtest=IdentityTest test` runs each passed 16 tests. A disposable startup experiment tolerated a three-second initialization delay and rejected a failing SQL script. GitHub Actions verification is pending.

**Test cleanup · 2026-12-22.** Consolidated three tests into the real question API, session and schema discovery checks. Removed the temporary analysis controller. Local `./mvnw -o -B -ntp spotless:apply clean verify` passed all 158 tests with zero skips. The full suite started two PostgreSQL and two Redis containers, down from three of each in the preceding local run.

## Backlog

No remaining roadmap entries.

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
- [F010 Question workspace](features/F010-question-workspace.md) — Accepted on 2026-12-22. Private question-to-table workflow with inspectable SQL, typed bindings and owner-only answer retrieval. Completes M1.

### M2 · Explain and remember

- [F011 Shared glossary](features/F011-shared-glossary.md) — Accepted on 2026-12-22. Shared definitions with analyst aliases, literal search and versioned edits and deletes.
- [F012 Definition retrieval](features/F012-definition-retrieval.md) — Manually accepted on 2026-12-22. Definition answers and calculations preserve the shared wording used for each private answer.
- [F013 Private history](features/F013-private-history.md) — Accepted on 2026-12-22. Owner-only conversations preserve every submitted version across retries, edits, failures and account removal.
- [F014 Clarification and learning in chat](features/F014-clarification-and-learning-in-chat.md) — Accepted on 2026-12-22. Visible assumptions, clarification points and confirmed shared glossary changes.
- [F015 Analytical correctness](features/F015-analytical-correctness.md) — Accepted on 2026-12-24 after manual retesting. Declared column choices, named bindings and regression checks for revenue, ratios and rankings.
- [F016 Charts and evidence](features/F016-charts-and-evidence.md) — Accepted on 2026-12-24. Deterministic bar and line charts alongside the original results table. Completes M2.

### M3 · Investigate and revise

- [F017 Investigation lifecycle](features/F017-investigation-lifecycle.md) — Accepted on 2026-12-24. Bounded asynchronous investigations with private progress streams, cancellation and restart recovery.
- [F018 SQL correction](features/F018-sql-correction.md) — Accepted on 2026-12-24. One revalidated SQL correction per investigation and bounded Gemini 5xx retries.
- [F019 Adaptive investigation](features/F019-adaptive-investigation.md) — Accepted on 2026-12-24. Dependent checks, bounded aggregate summaries and private evidence for each step.
- [F020 Evidence-backed findings](features/F020-evidence-backed-findings.md) — Accepted on 2026-12-24. Verified cell citations, separate hypotheses and limitations, and retained evidence after ordinary follow-up failures.
- [F021 Conversational reanalysis](features/F021-conversational-reanalysis.md) — Accepted on 2026-12-25. Contextual replies, saved result references and fresh calculations with current glossary definitions.
- [F022 AI evaluation](features/F022-ai-evaluation.md) — Accepted on 2026-12-25. Offline regression checks and separate live evaluation. Four live quality misses are recorded for follow-up.

### M4 · Deliver and verify

- [F023 Report download](features/F023-report-download.md) — Accepted on 2026-12-25. Browser PDF export of selected saved responses with shared content filters, complete tables and charts.
- [F024 Conversation improvements](features/F024-email-delivery.md) — Accepted on 2026-12-26. Branching conversations, private search, formatted SQL, monochrome themes, connectivity recovery and a modular frontend with independent scrolling.
- [F025 Reliability and capacity](features/F025-reliability-and-capacity.md) — Accepted on 2026-12-26. Added monitoring, verified failure recovery and fixed a session race during progress streaming. All five [Quick scenarios](../performance/RESULTS.md) passed. Full remains optional.
- [F026 Release and portfolio](features/F026-release-and-portfolio.md) — Accepted on 2026-12-27. The portfolio uses live Gemini with the operator’s backend credential and guided exploration.
- [F027 Portfolio dataset and guided exploration](features/F027-portfolio-dataset-and-guided-exploration.md) — Accepted on 2026-12-27. Added the shared V2 seed, explicit upgrade, schema explorer and editable starters. Live model variability remains documented.

## Tracker maintenance

Move a feature from Backlog to Current state when discussion starts and link its permanent record. Update the stage, decisions, blockers, manual checklist and next action at every transition. After explicit acceptance move its link to Done under the milestone and identify the next unblocked feature.
