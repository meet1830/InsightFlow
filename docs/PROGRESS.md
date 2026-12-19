# InsightFlow development progress

Read [Requirements](REQUIREMENTS.md) and the [roadmap](ROADMAP.md) before this tracker. The roadmap defines scope and dependencies. This file records status and the next action.

## Current state

| Item | Status |
| --- | --- |
| Milestone | M1 · Ask and verify |
| Completed | F001 Project foundation, F002 Identity and private access |
| Next feature | F003 Team administration · Backlog |
| Pending manual testing | None |
| Blockers | None known |

**Next action.** The developer will push and merge F002 manually. Begin the [F003 team administration discussion](ROADMAP.md#m1--ask-and-verify) when requested. Cover listing, admission by email and revocation during an existing session. Obtain design approval before coding.

## Backlog

| Milestone | Features |
| --- | --- |
| [M1 Ask and verify](ROADMAP.md#m1--ask-and-verify) | F003, F004, F005, F006, F007, F008, F009, F010 |
| [M2 Explain and remember](ROADMAP.md#m2--explain-and-remember) | F011, F012, F013, F014, F015, F016 |
| [M3 Investigate and revise](ROADMAP.md#m3--investigate-and-revise) | F017, F018, F019, F020, F021, F022 |
| [M4 Deliver and verify](ROADMAP.md#m4--deliver-and-verify) | F023, F024, F025, F026 |

## Done

### M1 · Ask and verify

- [F001 Project foundation](features/F001-project-foundation.md) — Manually accepted on 2026-12-15. Spring Boot and React health checks, local builds, CI configuration and Compose smoke test.
- [F002 Identity and private access](features/F002-identity-and-private-access.md) — Accepted on 2026-12-19. Keycloak login and logout, Redis sessions and independent role checks.

## Tracker maintenance

Move a feature from Backlog to Current state when discussion starts and link its permanent record. Update the stage, decisions, blockers, manual checklist and next action at every transition. After explicit acceptance move its link to Done under the milestone and identify the next unblocked feature.
