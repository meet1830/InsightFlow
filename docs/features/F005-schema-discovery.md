# F005 — Schema discovery

M1 · Ask and verify · R2 · Done · 2026-12-21

Depends on accepted [F004](F004-analytics-source-and-fixtures.md). On 2026-12-21 the developer explicitly approved PostgreSQL catalogs for precise metadata, per-call refresh for freshness and an internal service to keep the scope focused.

## Goal

Give F007 SQL generation and F008 validation an internal Java service that describes the business tables the analytics reader can access. Each consumer can request current metadata independently. A column removed after generation must be absent when validation requests a fresh snapshot.

## Approved design

- Use F004's qualified analyticsJdbc and fixed PostgreSQL catalog queries in one read-only, repeatable-read transaction on the analytics pool. This gives multiple queries a consistent view. Release the connection before returning an immutable snapshot.
- Discover ordinary and partitioned tables across all non-system schemas with schema USAGE and table SELECT. Exclude temporary objects and dropped columns. F004 provisions grants in public. Other schemas need equivalent database grants, with no application registration.
- Preserve exact schema and table names, column order, formatted types including precision and scale, nullability and optional table and column comments. Return primary and unique constraints and declared foreign keys with ordered column pairs and qualified targets. Omit links to inaccessible objects. Treat comments as untrusted text and infer no joins from names.
- Read afresh on every call. Return a safe failure if discovery fails, with no partial or stale fallback and no application database retry. A snapshot cannot prevent changes after it is read. F008 and F009 own validation and execution failures.

Leave views, sampling business rows, model calls, SQL generation and execution, HTTP endpoints and UI outside F005. Verify the service directly through PostgreSQL integration tests.

## Alternatives and trade-offs

JDBC DatabaseMetaData is more portable. PostgreSQL catalogs give direct control over privilege filtering, formatted types, comments and composite constraints for our single supported database. The cost is PostgreSQL-specific SQL.

A timed cache reduces repeated reads but can retain removed columns until expiry. Start with per-call discovery for the small fixture and measure before adding invalidation or background refresh.

## Acceptance checks

1. Discover all eight fixture tables and seven declared foreign keys. Verify orders.customer_id references customers.id, order_items.unit_price retains numeric(12,2), customers.city is nullable and fixture comments match.
2. Add a column to orders as the owner, change its comment and drop it. Check each committed change on the next call without a restart or registration.
3. Create a second granted schema with a duplicate table name and a composite foreign key. Verify distinct qualified names and correct column pairing. Exclude an ungranted table, system objects and application storage.
4. After successful discovery, interrupt reader access. Verify a sanitized failure with no stale snapshot or leaked connection. Restore access and confirm the next call succeeds.

## Implementation walkthrough

SchemaDiscovery.discover() calls Access.requireAnalyst() before opening a reader transaction. PostgresSchemaDiscovery uses a transaction manager local to analyticsJdbc so application JPA configuration stays unchanged. Two catalog queries share a repeatable-read snapshot. The first collects tables and columns by relation ID. The second pairs source and target columns by constraint position, even when that order differs from the table definition.

The returned list and its nested lists are immutable. Missing comments are null. Discovery reads no business rows. Database failures produce SchemaDiscovery.Unavailable. A successful snapshot describes one point in time and cannot guarantee that a subsequent query will still work.

## Automated verification

From backend/insightflow-app, `./mvnw -B -ntp spotless:apply verify` passed 34 tests. After adding the Spring anonymous access test, `./mvnw -B -ntp verify` passed all 35 tests including six discovery tests, with zero failures, errors or skips. Spotless passed and JaCoCo generated the report. Maven reported HTTP 401 warnings for two metadata feeds but resolved the build. No client or HTTP changes. Frontend checks were outside this verification.

## Manual checklist

Use JDK 25 and running Docker. From backend/insightflow-app run `./mvnw -B -ntp -Dtest=SchemaDiscoveryTest test`. Testcontainers supplies disposable PostgreSQL and Redis instances. No running Compose stack or model credentials are required.

For hands-on inspection, debug SchemaDiscoveryTest in IntelliJ with the backend module as the working directory. The successful discovery tests stub analyst authorization and use the real reader. The anonymous test uses the Spring service directly.

- [ ] In describesOnlyBusinessTablesAndDeclaredRelationships pause after discovery. Inspect eight tables, seven foreign keys, orders.customer_id pointing to customers.id and numeric(12,2) on order_items.unit_price.
- [ ] Step through refreshesAfterEachCommittedChange. Inspect the orders() return values. The channel column appears, its new comment remains literal text and the column disappears on the final call.
- [ ] Inspect pairsCompositeKeysInConstraintOrderAndOmitsHiddenTargets. Confirm extra.orders is distinct from public.orders, Y maps to b, x maps to a and hidden is absent.
- [ ] Run both access denial tests. Anonymous and non-analyst calls must fail.
- [ ] Debug failedKeyReadDiscardsColumnsAndReleasesConnection. The test temporarily revokes catalog access inside its disposable database. Expect a sanitized failure, zero active reader connections and eight tables again after restoration.

**Interview question.** Why use repeatable read for two catalog queries if the next discovery always fetches fresh metadata? Explain how a concurrent schema change could otherwise mix columns from one version with keys from another.

## Acceptance

The developer accepted F005 on 2026-12-21. No outstanding defects were reported. Discovery remains PostgreSQL-specific and reads catalogs on each call. Measure discovery cost before considering caching. F008 and F009 will need to handle schema changes after discovery.
