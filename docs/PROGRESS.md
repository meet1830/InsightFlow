# InsightFlow development progress

Read [Requirements](REQUIREMENTS.md) and the [roadmap](ROADMAP.md) before this tracker. The roadmap defines scope and dependencies. This file records status and the next action.

## Current state

| Item | Status |
| --- | --- |
| Milestone | M1 · Ask and verify |
| Completed | F001 Project foundation |
| Next feature | F002 Identity and private access · Backlog |
| Pending manual testing | None |
| Blockers | None known |

**Next action.** Begin the [F002 discussion](ROADMAP.md#m1--ask-and-verify). Create `docs/features/F002-identity-and-private-access.md` when discussion begins. Agree on verified sign-in, sign-out, independent roles and server-side access checks. Leave team administration and membership changes to F003. Record design approval before implementation.

## Backlog

| Milestone | Features |
| --- | --- |
| [M1 Ask and verify](ROADMAP.md#m1--ask-and-verify) | F002, F003, F004, F005, F006, F007, F008, F009, F010 |
| [M2 Explain and remember](ROADMAP.md#m2--explain-and-remember) | F011, F012, F013, F014, F015, F016 |
| [M3 Investigate and revise](ROADMAP.md#m3--investigate-and-revise) | F017, F018, F019, F020, F021, F022 |
| [M4 Deliver and verify](ROADMAP.md#m4--deliver-and-verify) | F023, F024, F025, F026 |

## Done

### M1 · Ask and verify

- [F001 Project foundation](features/F001-project-foundation.md) — Manually accepted on 2026-12-15. Spring Boot and React health checks, local builds, CI configuration and Compose smoke test.

## Tracker maintenance

Move a feature from Backlog to Current state when discussion starts and link its permanent record. Update the stage, decisions, blockers, manual checklist and next action at every transition. After explicit acceptance move its link to Done under the milestone and identify the next unblocked feature.
