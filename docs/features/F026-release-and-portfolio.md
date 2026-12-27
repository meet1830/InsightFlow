# F026 Release and portfolio

**Done · 2026-12-27 · M4 · R1–R6**
Depends on [F025](F025-reliability-and-capacity.md), accepted. Developer approved the revised scope on 2026-12-26.

## Goal

A reviewer can start InsightFlow from a clean checkout, demonstrate a private investigation and inspect saved work. Use the existing Compose deployment, [release rehearsal](../REQUIREMENTS.md#6-release-rehearsal) and [capacity evidence](../../performance/RESULTS.md).

## Approved decisions

1. Use live Gemini with the operator's existing backend credential. Interviewers should be able to explore for 5–10 minutes with only their analyst login. Keep CI offline. The developer excluded scripted demo mode on 2026-12-27.
2. Skip backup and restoration for the disposable portfolio dataset. Still verify startup migrations and application behavior on interrupted work. This does not change retention rules.
3. Keep hosted deployment separate. The local Compose credentials are public. Revisit deployment configuration and shared quota controls before public access.

Exclude new analyst features, release publication, glossary retention changes and a mandatory Full load run.

## Acceptance checks

- Follow the README from an empty environment. Verify healthy services, successful Flyway migrations and a second startup with no duplicate seed or migration effects.
- Sign in, ask for the latest five orders, inspect SQL and results, investigate a decline, revise the question and export a saved PDF. Confirm another analyst cannot fetch the saved answer.
- Run the section 6 cases and record inputs, expected evidence and outcomes by model mode. Interrupt an active investigation, restart and retry successfully while preserving the interrupted version, as exercised in F025's Playwright fault checks.
- Provide a short demo script, architecture and sequence diagrams, and reproducible API examples covering authentication, submission, progress and saved results. Record passed, failed and skipped checks separately.
- Include F022 live misses and F025 conditions and limitations. Explain the short sampling window, four-analyst local workload, burst rejection at eight, sequential conversation reads and unverified Full run. Disclose outstanding glossary deletion debt.

## Release rehearsal and handoff

[Start locally](../DEVELOPMENT.md#run-the-demo) and follow the [interviewer walkthrough](../RELEASE.md). The backend already reads the operator credential through Compose. No browser configuration or credential changes were needed. The smoke test discovers the demo and application SQL files and compares them to successful Flyway entries on fresh volumes and after restart. This checks migration coverage. It cannot establish analytical correctness.

### Manual checklist

Retained for future rehearsals. Individual manual results were not reported.

- Register as an analyst with no personal API key. Run the walkthrough, inspect SQL, change the period and compare the saved PDF with the selected version. Try the API example and verify a second analyst receives 404 on the saved version.
- Use the [section 6](../REQUIREMENTS.md#6-release-rehearsal) fixed clock and inputs. Verify annual revenue boundaries, AOV eligibility and refunds, both product rankings after a state change, monthly revenue and the unrounded category return ranking against independent SQL. See [F015](F015-analytical-correctness.md).
- Compare the volume and order-value fixtures from [F019](F019-adaptive-investigation.md). Verify different next checks and no unsupported marketing claim. Change the shared threshold from ₹50,000 to ₹75,000 and verify both comparison periods use the new definition while the old PDF keeps the original.
- Check the row cap, cancellation and unavailable model outcomes. During an active investigation restart the local backend with `docker compose restart backend`. Reopen history, verify interruption, retry and inspect both versions. This tests application lifecycle only.
- Record live deviations separately from offline results.

**Interview question.** Why does hiding a provider key in Spring Boot protect its value while still allowing a visitor to consume the operator's quota? Explain the difference between per-investigation bounds and a shared usage budget.

## Verification · 2026-12-26

- Passed `cd backend/insightflow-app && ./mvnw -B -ntp verify` with 280 tests and zero skips.
- Passed `cd frontend && npm run verify` with 74 tests and a production build. Vite warned about the 541.49 kB chart chunk.
- First `./scripts/smoke.sh` failed because port 25432 was occupied. Separated smoke dependencies from performance ports. Rerun passed with fresh Compose storage, all eleven migrations, unchanged migration history on restart and session storage checks.
- Checked local documentation file links, API example syntax with Node and whitespace with `git diff --check`.
- Skipped live Gemini calls, interactive browser rehearsal, separate performance and fault runs. The key entry exists in ignored local configuration. Its validity and quota were not tested. The documented F022 and F025 numbers are historical. No public deployment was made.

## Acceptance · 2026-12-27

The developer accepted F026 and closed the first release roadmap. [F027](F027-portfolio-dataset-and-guided-exploration.md) records the subsequent live browser checks, benchmark misses and capacity measurements. Live answer variability and glossary deletion remain known limitations. Public hosting is outside the release scope.
