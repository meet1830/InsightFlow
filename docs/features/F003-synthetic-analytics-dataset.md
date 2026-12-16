# F003 — Synthetic analytics dataset and reference calculations

**Done · 2026-12-16** · The developer explicitly approved all three recommendations. Separate migrations preserve schema history, fixed fixtures make results auditable and order-month revenue plus unit returns support comparable cohorts.

## Goal and boundaries

Give the [Core demo](../REQUIREMENTS.md#2-product-and-demonstration-scenario) a reproducible Indian e-commerce dataset and independently checkable answers. Later query generation and evaluation can compare ordered results against these answers.

Reuse [F001](F001-project-foundation.md) Compose and CI. [F002](F002-authentication-authorization.md) requires no application database. Keep its sign-in and ownership tests independent of the dataset. Leave application connectivity, restricted runtime credentials and discovery to F004, execution to F007, retrieval to F010 and scale experiments to F022. No UI, model calls, application persistence, tenant model or real customer details.

## Approved design

- Run a dedicated PostgreSQL database with Compose. Apply versioned Flyway SQL migrations in a separate setup job. Load the small fixture explicitly in a transaction with a repeatable local seed command. Keep setup credentials out of the backend. A plain SQL bootstrap is simpler initially, but Flyway records applied versions and detects edits as the schema evolves.
- Keep one hand-authored fixture with stable IDs and fixed dates. Use 2026-12-01 at midnight in Asia/Kolkata as the reproducible demo clock. Cover June through November in both 2025 and 2026, with boundary rows outside those windows. A rolling generator keeps dates fresh but makes expected answers harder to audit. Future demos must show the reference date or refresh the fixture.
- Model regions (states), synthetic customers, categories, products, orders, order items, payments and returns. Each order records its shipping state and customer. Each item records product, quantity and discounted unit price. Payments record order-level attempts and captures. Returns record item-level quantities, refund amounts and status. Allow split captures and multiple partial returns. A flat sales table would hide the join errors the demo needs to detect.

## Approved metric definitions v1

Use half-open local date windows and exact INR amounts to two decimal places. Include completed orders only, retaining completed status after refunds. Exclude shipping and tax from fixture amounts. Use the shipping state at purchase and the order placement month.

- **Net revenue** equals captured payments less settled refunds known at the snapshot. Aggregate each independently per order before joining. Ignore failed attempts and pending refunds. Attribute later refunds to the original order month. This lets a historical month change when a refund settles. Refund-month attribution would instead answer a cash-flow question.
- **Category return rate** equals settled returned units divided by purchased units on completed orders in the same window and scope. Count partial returns by quantity. An order-based rate would give a single returned unit the same weight as a full order return. Omit categories with no eligible units. Rank by unrounded rate descending, then category ID ascending, take five and display percentages to two decimal places.

### Worked example for the fixture

One Maharashtra order placed in June has two lines worth ₹600 and ₹400. The first contains three ₹200 units. Two captures of ₹700 and ₹300 fund the order. Two separate ₹200 refunds settle against the first line in July. June receives ₹600 net and one order. The first line contributes two returned units out of three purchased. Joining captures directly to refunds repeats each amount twice and incorrectly yields ₹1,200.

## Acceptance criteria and verification plan

1. From a clean database, migrate, seed, then repeat both steps. Verify identical ordered rows and counts, no duplicate keys and no dependence on host time or timezone. Run verification against real PostgreSQL in CI.
2. Reject orphan items and invalid quantities. Check captured totals against completed order line values and cumulative settled returns against purchased quantities and amounts. Demonstrate a failing over-return in a rolled-back test.
3. Compare reference SQL with independently hand-calculated expected rows for Maharashtra monthly revenue in both six-month windows. Include a different state, failed payment, cancelled order, pending refund and local midnight boundaries. Verify the worked order separately and demonstrate the incorrect join fails the expected result.
4. Show a fully refunded completed sale as ₹0 in a dedicated scope and a period without eligible orders as no rows.
5. Verify top five categories against hand-calculated results with at least six eligible categories, a tie at the cutoff, a partial return and an unsold category.
6. Document setup, seed, verification and a failure experiment. Confirm existing application startup remains independent of analytics setup.

## Compose consolidation

The developer approved one root compose.yaml with separate networks, profiles and credentials on 2026-12-16. Keep migration and database access isolated while simplifying local orchestration.

## Implementation and schema evolution

The root project uses the analytics profile for PostgreSQL and the setup profile for PostgreSQL plus Flyway. Only those services join the internal analytics network. Neither publishes ports. The helper targets them explicitly and stops only PostgreSQL. Keycloak checks credentials on startup so Compose can load the file for analytics without app secrets. The old project volume was retained separately and the new volume seeded from scratch. Flyway manages schema history in public. V1 creates the analytics schema. The seed uses a single transaction and explicitly replaces the eight fixture tables. The reference queries use session-local views. Verification rolls back its test mutations. Cross-row totals are fixture checks, not write-time database constraints.

To add sellers later, for example, create a new migration such as `ops/analytics/migrations/V2__sellers.sql` and run `./ops/scripts/analytics.sh migrate`. This applies pending migrations without running the seed. Leave V1 intact. Update the seed, replay comparison and expected results for any new fixture relationships. F004 will handle refreshing approved metadata. Adding a table alone grants no query capability.

## Verification on 2026-12-16

- Passed `bash -n ops/scripts/analytics.sh`, Compose configuration validation with a placeholder password and `git diff --check`.
- Passed the migration SQL in a transaction and two seed/reference/verification cycles using a temporary PGlite runner under UTC and America/New_York. Changing the ₹700 capture to ₹701 triggered the expected capture mismatch.
- After Docker resumed, the first run failed because Docker Hub could not resolve Flyway 11.8.2. Pinned 11.20.3-alpine and reran `./ops/scripts/analytics.sh test` successfully on PostgreSQL 17. Both migration and seed cycles passed with identical ordered snapshots across all eight tables.
- Changing the expected November amount to 241.50 in a streamed copy triggered “monthly totals”. Unmodified `./ops/scripts/analytics.sh verify` passed without reseeding.
- `./ops/scripts/smoke.sh` passed including backend outage detection and recovery. Hosted CI has not run.

### After consolidation

- Root Compose configuration validated for default, analytics and setup profiles. The default enables only the three application services.
- `./ops/scripts/analytics.sh test` passed on the fresh root volume. Stop, migrate and verify also passed with `COMPOSE_DISABLE_ENV_FILE=1`, preserving data across restart.
- `./ops/scripts/smoke.sh` passed including backend recovery. Running Keycloak with `--env-file /dev/null` failed as expected with a missing BFF_SECRET.

## Readability review

The developer approved the F001–F003 cleanup and requested separate implementation and cleanup commits on the F003 branch. Preserve behavior while simplifying configuration, error handling, frontend state and reference calculations.

The first commit preserves the reviewed F003 baseline. The cleanup separates Keycloak client setup from access policy, centralizes issuer configuration, simplifies sample ownership checks and standardizes unexpected MVC errors. The Maven artifact is now `insightflow-app`. The UI separates session, workspace, administration and service status with validated responses. The seed specifies columns and the comparison checks dated rows in both directions with EXCEPT ALL. The Flyway migration remains unchanged.

### Cleanup verification

- `./mvnw -B -ntp clean verify` passed all 13 tests, Spotless and ArchUnit. The new failure test initially received 401 until the MockMvc request explicitly supplied a test user. The authenticated response and request log now show 500 with matching request IDs and no private diagnostics.
- `npm run verify` passed type checking, lint, formatting, 14 tests and production build. Malformed list, detail and administration responses are covered.
- `./ops/scripts/analytics.sh test` passed on the local volume and an isolated fresh project. A missing password on the initialized test volume stopped migration without generating a replacement. Replacing the completion predicate with true in a temporary query triggered “Cancelled order entered cohort” as expected.
- The local Compose smoke test passed after extracting Keycloak startup validation. Hosted CI is pending the pull request.

## Manual checklist

From the repository root with Docker Compose running, use the dedicated demo database only.

1. Run `./ops/scripts/analytics.sh test`. This replaces demo rows twice. Expect the same rows on replay and “Analytics checks passed”.
2. Check June through November Maharashtra revenue in INR. Expect 300, 350, 400, 450, 500, 550 in 2025 and 600, 500, 300, 200, 300, 240.50 in 2026. Each month has one completed order.
3. Check Electronics 100%, Apparel 66.67%, Footwear 50%, Home 25%, Beauty 20%. Beauty wins the tie with Sports by ID.
4. Run `./ops/scripts/analytics.sh verify` without reseeding. Assertions cover Karnataka June ₹0 versus July no rows, the doubled join, invalid keys, zero quantity and excess returns.
5. For a failure experiment, temporarily change the expected 240.50 in verify.sql to 241.50. Expect a nonzero exit with “monthly totals”. Restore it and verify again. Run `./ops/scripts/analytics.sh stop` to retain the volume and stop containers.
6. With the application running, sign in as an analyst, open your sample conversation and sign out. Sign in as the administrator and verify the administration summary.

**Interview question** — Why does grouping payments and refunds separately by order prevent double counting, and why would SUM(DISTINCT amount) lose legitimate refunds in the worked example?

## Acceptance

On 2026-12-16 the developer confirmed manual verification and accepted F003 and the F001–F003 cleanup. No known issues block F004. The demo still uses a fixed snapshot date. After the developer merges the pull request, discuss restricted database connectivity and schema discovery in F004.
