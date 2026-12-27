# F004 — Analytics source and fixtures

M1 · Ask and verify · R2, R3 · Done · 2026-12-21

Depends on accepted [F001](F001-project-foundation.md). On 2026-12-20 the developer approved the shared PostgreSQL instance, separate databases and pools, fixture model and verification plan.

## Goal and scope

Give the backend a read-only JDBC connection to a reproducible Indian e-commerce dataset. Provide known answers for testing later SQL generation. Leave discovery to F005, model integration and SQL generation to F006–F007, validation and bounded execution to F008–F009 and the UI to F010. Expose no query endpoint here.

## Approved design

Host insightflow and insightflow_analytics on the same PostgreSQL 17 instance in Compose and Testcontainers. This reduces local setup and memory overhead compared with two containers. The databases share resources and cluster roles. Each pool still needs its own database URL and credentials.

Support both fresh installs and existing memberships volumes without deleting application data. Reserve the current bootstrap superuser for administration and use a non-superuser application login. Restrict CONNECT grants, including PUBLIC defaults, so neither runtime login can connect to the other database. Verify both directions on the shared instance.

Keep application JPA and Flyway on their current connection. Give Spring JDBC a separately configured, bounded analytics pool with only reader credentials. Provision the source outside the backend with a separate owner. Grant the reader schema usage and SELECT on current and future business tables created by that owner. Deny schema creation, temporary tables and mutations through database privileges. Never fall back to application credentials.

Use versioned SQL files shared by local setup and integration tests. Fixed rows make expected values easy to audit. A generated dataset would help load testing later but makes individual discrepancies harder to trace. Document an analytics-only rebuild and keep synthetic data out of production setup.

## Fixture model

- Orders reference customers and the shipping region at purchase. Use regions for state comparisons. Store placement instants and order status.
- Order items reference orders and products. Products reference categories. Record purchased units and unit price at sale.
- Payments record capture attempts per order. Returns record units, refund amount and settlement status per order item. Allow multiple captures and partial returns on one order to expose double counting.
- Use stable keys, foreign keys, table and column comments, exact INR decimals and synthetic values. Include missing optional data, cancelled orders, failed payments, pending returns, tied timestamps, two states and month boundaries.
- Freeze the rehearsal clock at 2026-12-01 00:00 Asia/Kolkata. Use inclusive starts and exclusive ends in local time. Keep metric definitions in test references and documentation.

## Acceptance checks

1. Start clean and rebuild analytics twice. Compare all eight tables by stable ID and value. Confirm an existing application membership survives. Verify keys and comments are available to the reader.
2. Read the latest five orders through backend JDBC ordered by placement time then ID, both descending. Compare exact IDs with a hand-calculated list including a tie.
3. Compare independent SQL with checked-in expected totals for June through November in both 2025 and 2026. Sum captures and settled refunds separately per completed order, subtract refunds and group by order month. Maharashtra November must yield ₹550.00 in 2025 and ₹240.50 in 2026. Demonstrate that joining raw captures to refunds gives an incorrect total.
4. Verify the exact category ranking by settled returned units divided by purchased units for completed orders. Omit zero denominators and sort by unrounded rate descending then category ID ascending. Include a tie and a category with no purchases.
5. Against real PostgreSQL, verify the reader can select from a newly owner-created business table. Attempt INSERT, UPDATE, DELETE, TRUNCATE and permanent and temporary table creation. Expect permission errors and unchanged fixtures. Confirm the application database accepts its own credentials and rejects analytics credentials. Verify a failed analytics login never routes queries to application storage.

## Implementation walkthrough

1. Compose waits for PostgreSQL, then runs [setup.sql](../../infra/analytics/setup.sql) before starting the backend. It transfers existing membership and Flyway tables to the application login. Both runtime users lose cross-database access through explicit CONNECT grants and removal of PUBLIC privileges.
2. The provisioning session assumes the non-login analytics owner role. It applies [V1.sql](../../infra/analytics/V1.sql) in a transaction on first setup or explicit rebuild. Future tables created by this owner in public inherit reader access. The demo uses the presence of orders as its initialization marker. It does not repair arbitrary schema drift.
3. [AnalyticsConfiguration](../../backend/insightflow-app/src/main/java/com/meetmehta/insightflow/analytics/internal/AnalyticsConfiguration.java) keeps both analytics beans out of default injection. Spring Boot still configures the application pool for Flyway, JPA and ordinary JDBC. Consumers request the analyticsJdbc qualifier explicitly. The reader pool starts with zero minimum idle connections, allows four concurrent connections and waits up to five seconds for a connection. These are initial settings, not measured capacity or query time limits.
4. [AnalyticsTest](../../backend/insightflow-app/src/test/java/com/meetmehta/insightflow/analytics/internal/AnalyticsTest.java) exercises the same provisioning scripts on disposable PostgreSQL. Raw connections with JDBC read-only mode disabled test PostgreSQL grants independently of pool settings.

## Manual checklist

Use Docker Compose from the repository root. Use a disposable demo for rebuilds. The [README](../DEVELOPMENT.md#analytics-demo) covers local setup and how to replace only the eight fixture tables.

1. Run `docker compose up -d --build --wait`. Check `docker compose ps -a` for a successful provision exit and healthy backend. Sign in and confirm a known membership or register a demo account.
2. Open `docker compose exec database psql -U analytics_reader -d insightflow_analytics`. Use `\dt` to see eight tables and `\d+ orders` to inspect keys and descriptions. Run these statements individually.

```sql
SET TIME ZONE 'Asia/Kolkata';
SELECT id, placed_at FROM orders ORDER BY placed_at DESC, id DESC LIMIT 5;
SELECT amount FROM payments WHERE order_id = 12 AND status = 'captured';
SELECT r.refund FROM returns r JOIN order_items i ON i.id = r.item_id
WHERE i.order_id = 12 AND r.status = 'settled';
UPDATE orders SET status = 'pending' WHERE id = 12;
SELECT status FROM orders WHERE id = 12;
```

3. Expect IDs 14, 13, 15, 12 and 11. Order 12 has ₹200 + ₹281 captured and ₹100 + ₹140.50 refunded. The update should fail with permission denied and the status should remain completed. Exit with `\q`.
4. Run `docker compose exec database psql -U analytics_reader -d insightflow -c 'SELECT count(*) FROM membership'`. Expect a connection denial before SQL executes.
5. Use the README rebuild command twice. Repeat the order check and confirm the same account still signs in with its previous permissions. Stop with `docker compose down` to retain data.

## Reference answers and learning

For Maharashtra, June through October each yield ₹100 in both years. November yields ₹550 in 2025 and ₹240.50 in 2026. A raw join pairs each of two captures with both settled refunds, doubling November 2026 to ₹481. Across all completed orders, Books and Clothing each return one of two units. Category IDs 2 and 3 rank in that order, followed by Home (0 of 15). Sports has no eligible purchases.

**Interview question.** Why does a JDBC read-only hint alone fail to establish a security boundary, and how would you prove that the database still denies writes if the client disables it?

## Verification on 2026-12-20

- Passed `./mvnw -o -B -ntp spotless:apply verify` in backend/insightflow-app with JDK 25. All 29 tests passed including nine analytics tests, zero skipped. Corrected an initial test container declaration compile failure before rerunning.
- Passed `docker compose config -q` and `./scripts/smoke.sh` including backend and Redis outage recovery. The smoke run preceded a final guard on explicit rebuild flags. The final Testcontainers suite exercised the updated script on initialization and rebuild.
- Passed `git diff --check`. Frontend unit checks skipped because client code did not change. The smoke test built the frontend and checked its proxy.
- The upgrade test simulated legacy table ownership on disposable PostgreSQL. The developer's existing volume was left untouched.

## Acceptance

The developer accepted F004 on 2026-12-21. Fixture setup still relies on the orders table as its initialization marker. Revisit schema version tracking when the demo needs incremental migrations. F005 Schema discovery is ready for discussion after the developer pushes and merges F004.
