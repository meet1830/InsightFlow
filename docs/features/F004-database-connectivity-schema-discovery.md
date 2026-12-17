# F004 — Database connectivity and schema discovery

**Done · Accepted on 2026-12-17** · The developer explicitly approved all three recommendations for direct metadata access, least privilege and simple single-instance refresh.

## Goal and dependencies

Give the planner a reliable description of the approved [F003 dataset](F003-synthetic-analytics-dataset.md). Use the F001 analytics Java API boundary and [F002 roles and CSRF protection](F002-authentication-authorization.md). Keep SQL execution for F007, indexing for F009 and remote access for F031. Defer application persistence, multiple sources and a dedicated admin screen.

## Approved decisions

1. **Runtime access.** Use a dedicated HikariCP pool and Spring JDBC inside analytics. Provision a non-owner PostgreSQL login during setup with schema usage and SELECT on explicit columns. Keep setup credentials outside Spring Boot and keep future application writes on a separate connection. Column grants require maintenance but prevent a new column on an existing table from becoming readable automatically. JPA adds little for catalog queries.
2. **Discovery.** Read PostgreSQL catalogs for types, nullability, comments, primary and unique keys and foreign keys. Add table and column comments in a new Flyway migration. Compared with portable JDBC metadata, catalog SQL ties one adapter to PostgreSQL but gives direct control over the metadata query. Intersect discovery with a versioned list of approved tables, columns and join edges and effective read privileges. Treat comments as descriptive text only. Automatic inclusion would let a migration silently expand planner scope.
3. **Refresh.** Load on first authorized use. Publish a complete immutable snapshot in memory with a content version and refresh timestamp. Allow ADMIN to inspect and refresh via GET /api/v1/admin/schema and POST /api/v1/admin/schema/refresh. Allow ANALYST to use the scoped Java API for planning. Enforce roles in services. A single instance avoids persistent storage and polling, but changes require refresh or restart. Serialize refreshes and make the catalog unavailable after failure until a successful reload to avoid serving stale permissions.

## Connectivity discussion · 2026-12-17

The developer agreed to Spring JDBC's `JdbcClient`, the PostgreSQL JDBC driver and a dedicated HikariCP pool for fixed catalog queries. Spring manages JDBC resources while keeping the SQL visible. JPA remains an option for future application records such as saved reports.

Spring Boot can configure jOOQ against a single datasource with little extra wiring. Optional code generation adds a build step to keep Java types aligned with Flyway migrations. Generated types cannot establish current permissions. Revisit jOOQ in F007 when filters, grouping and joins vary by approved plan. It can share the analytics pool with discovery.

## Acceptance criteria

- Against migrated PostgreSQL, verify eight tables, 29 columns, descriptions, keys and seven foreign keys including orders.shipping_region_id to regions.id. Exclude system tables and Flyway history.
- Verify the runtime login can read approved columns and cannot update, create analytics tables or read a newly added private column. Even an accidental grant must leave that column outside the catalog.
- Change a comment and refresh. Verify a new version, unchanged version on identical refresh and no partial reads. Remove a required grant and verify a sanitized unavailable response, then restore and refresh successfully. Keep sign-in usable during outages.
- Exercise the HTTP contract and Java service independently. Check unauthenticated requests, analyst-only admin access, missing CSRF on refresh and admin success. Verify no credentials or sample rows in responses or logs.

## Implementation and verification · 2026-12-17

Flyway V2 adds the reader, grants and descriptions. The migration helper sets the reader password separately using psql. The default demo keeps PostgreSQL internal. Native development opts into a separate network with a loopback port because the internal network alone refused host connections.

`PostgresDiscovery` reads one consistent catalog statement and checks it against the approved F003 columns and relationships. `SchemaService` checks roles before loading, shares one in-flight discovery attempt across callers, and hashes the ordered tables with SHA-256. The timestamp is excluded from the hash. The planner calls `SchemaCatalog.forPlanning()`. Admin requests return the same immutable structure under a separate role check. On a failed refresh the next authorized read retries discovery.

The snapshot is per process. Changes to grants or comments become visible after reload. Refresh after permission changes. PostgreSQL still enforces its grants independently. Readers wait for refresh, and only single-column keys in the approved schema are supported. F007 must recheck execution scope. No frontend screen or general SQL endpoint was added.

| Local command | Result |
| --- | --- |
| `./mvnw -ntp spotless:apply verify` in `backend/insightflow-app` | Passed 17 tests, including ArchUnit, authorization, CSRF, health and login redirect during outage. Spotless passed and JaCoCo report generated. |
| `./ops/scripts/test-discovery.sh` | Passed two PostgreSQL 17 integration tests plus two migration, seed and reference checks. Verified key counts, reader restrictions, accidental grant, version changes, revocation, HTTP 503 and recovery. |
| `./ops/scripts/smoke.sh` | Passed Compose build, login redirect, backend outage and recovery without analytics. |

Initial runs exposed missing per-request MockMvc authentication and a refused native database connection. Both were corrected and rerun. The database tests use MockMvc with simulated roles. The developer subsequently reported successful manual testing. Hosted CI remains pending.

## Manual checks

1. With Docker running and the [demo credentials](../../README.md) configured, run `./ops/scripts/analytics.sh migrate` then `docker compose up -d --build --wait` from the root. No reseed is required.
2. Sign in as `admin` at http://127.0.0.1:8081. Open `/api/v1/admin/schema` on the same host. Check eight tables, 29 columns, seven references and the link from `orders.shipping_region_id` to `regions.id`. Expect descriptions and no customer rows.
3. In the application tab's browser console, run the following. Expect 200, the same version and a later refresh timestamp.

```js
async function refreshSchema() {
  const { csrf } = await fetch('/api/v1/me').then(response => response.json())
  const response = await fetch('/api/v1/admin/schema/refresh', {
    method: 'POST',
    headers: { 'X-CSRF-TOKEN': csrf }
  })
  console.log(response.status, await response.json())
}
await refreshSchema()
```

4. Run `./ops/scripts/analytics.sh stop` and repeat `await refreshSchema()`. Expect 503 with generic Problem Details. Verify `/api/health` remains UP. Run `./ops/scripts/analytics.sh migrate` and retry refresh. Expect 200.
5. Sign out and sign in as `alice`. Expect 403 on the schema URL. In a signed-out browser expect 401.

**Interview question.** Why keep an application allowlist when PostgreSQL already enforces column grants? An accidental grant can broaden what the account reads. The independent policy still limits what enters planning context.

## Manual testing fix · 2026-12-17

The stopped PostgreSQL container referenced a removed Docker network ID. The current network with the same name had a different ID. The migration helper now retries once with only the database container recreated when Compose reports a missing network ID. Other startup failures propagate. The named data volume stays attached across recreation.

Local `./ops/scripts/analytics.sh migrate` reproduced the failure, recovered and applied V2. `./ops/scripts/analytics.sh verify` passed on the original rows. `./ops/scripts/test-discovery.sh` passed with the new disposable network removal scenario, dataset verification and both integration tests. Compose startup passed, health returned UP and anonymous schema inspection returned 401.

## Pre-commit review · 2026-12-17

The developer reported successful manual testing, requested R1–R5 and authorized a local commit conditional on passing regressions.

- **R1** A short synchronized section selects a shared Java FutureTask. JDBC runs outside the lock. Concurrent callers receive the same result or failure. A later request retries a failed load, and an explicit refresh replaces a completed snapshot. There is no backoff between separate attempts.
- **R2** Validate the whole reader file before Compose or psql consumes it. Reject extra entries without echoing credentials. The disposable test covers comments and duplicate keys.
- **R3** Logs identify database access failure, missing or inaccessible columns, missing descriptions and relationship mismatches without raw errors or identifiers. PostgreSQL privilege filtering can make a revoked column indistinguishable from an absent column.
- **R4** Separate SQL execution, table grouping, column mapping, description and completeness checks.
- **R5** Exercise concurrent success, shared failure and recovery, defensive copies and unmodifiable lists. Change a description and a join in disposable PostgreSQL to verify failure and recovery.
- **R6 technical debt** When introducing application persistence, replace global database health suppression with separate indicators. Keep analytics availability independent of sign-in.

### Final regression results · 2026-12-17

- Passed `./mvnw -ntp spotless:apply clean verify` in the backend. All 20 tests passed with no skips. Spotless, ArchUnit and JaCoCo reporting completed.
- Passed `./ops/scripts/test-discovery.sh`. All three real PostgreSQL tests passed with no skips, along with credential validation, seed replay, reference calculations and stale network recovery. Confirmed all four expected failure categories across both test logs.
- Passed `./ops/scripts/smoke.sh`, including the backend outage and recovery. Shell syntax and whitespace checks passed.
- Hosted CI was unverified at local handoff.

## Acceptance · 2026-12-17

The developer explicitly accepted F004 after manual testing and the R1–R5 regressions. Implementation and tests are in `d888fbf`. Carry R6 forward until application persistence arrives. Next up is F005 Spring AI integration.
