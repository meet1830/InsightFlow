# InsightFlow

InsightFlow is a conversational analytics project for Indian e-commerce. Analysts can ask questions and follow-ups, watch progress, cancel queries and inspect saved charts, tables, SQL and metric sources. See [the roadmap](docs/PROGRESS.md) for upcoming analytics features.

Shared setup lives in `ops/`. Compose mounts the realm from `ops/keycloak/`. The scripts under `ops/scripts/` configure and verify the whole application.

## Run the demo

Use Docker Compose, Bash and OpenSSL. From the repository root generate credentials once per checkout, then start the stack.

```sh
./ops/scripts/demo-env.sh  # once, skip if .env already exists
./ops/scripts/analytics.sh migrate
docker compose up --build --wait
```

The script creates a private, Git-ignored `.env` and refuses to overwrite an existing file. If you already have one, add missing values using [the template](.env.example) and independent outputs of `openssl rand -hex 18`. Keep the client secret private. Use only generated demo passwords.

For a new volume, run `./ops/scripts/analytics.sh setup` once after migration to populate the eight synthetic tables. **Setup replaces the analytics rows.** Use only `migrate` on an existing seeded volume. It preserves analytics data and saved answers. The backend now requires the application database. Flyway migrates it at startup.

Model calls are disabled by default. For live questions, supply `GEMINI_API_KEY` in the ignored root `.env` or shell, then run `docker compose -f compose.yaml -f ops/compose.live.yaml up -d --wait backend`. This sends the question, bounded analytical context for replies, approved business definitions and the full approved schema to Gemini and consumes API quota. The schema context includes reviewed descriptions, types, keys and joins. It excludes database comments and row values. Use `docker compose up -d --wait backend` to disable calls. For a deterministic browser run without a key, see [workspace checks](#workspace-checks).

Open [InsightFlow](http://127.0.0.1:8081) using that exact hostname. Select **Sign in with Keycloak**. Look up the corresponding password locally in `.env`.

| Username | Password variable | Expected access |
| --- | --- | --- |
| alice | ALICE_PASSWORD | Analyst workspace and Alice’s own history |
| bob | BOB_PASSWORD | Analyst workspace and Bob’s own history |
| admin | ADMIN_PASSWORD | Administration summary and schema management |

Select **Sign out**, then confirm logout in Keycloak to end single sign-on before switching accounts. Closing the confirmation screen leaves Keycloak signed in even though the app session is invalid. The [workspace checklist](docs/features/F008-analytics-workspace-streaming-and-charts.md#manual-acceptance) includes access-denial experiments.

Nginx serves React and proxies `/api`. Keycloak runs in development mode on loopback port 8180. This HTTP configuration is for local testing only. Use HTTPS and secure cookies for deployment. You can set `WEB_PORT` before starting Compose. After changing credentials or registered URLs, run `docker compose down` and recreate the containers to reimport the demo realm. Container removal discards local Keycloak state.

Try an outage in a second terminal.

1. Run `docker compose stop backend`. Select **Check now** or wait for the next 15-second poll. The page stays open and shows **Unavailable**.
2. Run `docker compose start backend`. Select **Retry** after startup. Expect **Available** again.
3. Run `curl -i http://127.0.0.1:8081/api/missing`. Expect HTTP 404 and a Problem Details body. Match its `requestId` to the `X-Request-Id` header and the JSON entry in `docker compose logs backend`.
4. Run `docker compose --profile analytics down` to stop the demo and keep the volume.

## Business definitions and pgvector

Run the demo setup above first. On an existing F009 volume use `./ops/scripts/analytics.sh migrate` and rebuild the app. The PostgreSQL 17 image now includes pgvector. The migration script installs the extension in `insightflow_app`. The application writer needs no extension privileges.

Before indexing, live chat uses both reviewed definitions. For semantic ranking, configure the live key above and run these commands from the repository root. Indexing sends the two glossary entries to Gemini. Once indexed, live analysis also sends each question and relevant metric hints for embedding. Use synthetic questions only.

```sh
docker compose -f compose.yaml -f ops/compose.live.yaml run --rm --no-deps backend --index-glossary
docker compose -f compose.yaml -f ops/compose.live.yaml up -d --wait backend
```

Expect `Indexed 2 glossary definitions` and a successful exit from the first command. Repeat after a definition or model revision. Sign in as Alice and ask “How do late refunds affect net revenue?” Check the F003 citation, then compare **Sources** on the monthly trend. The [F010 checklist](docs/features/F010-business-knowledge-rag.md#manual-acceptance) includes failure and offline checks.

## Develop locally

Generate the root `.env` as above. Use JDK 25 and Node.js 22.24.0 with npm. The Maven wrapper downloads Maven on first use. Run these commands from the root in separate terminals.

```sh
docker compose up -d --wait keycloak
NATIVE_ANALYTICS=1 ./ops/scripts/analytics.sh migrate
export APP_PASSWORD="$(cut -d= -f2 ops/analytics/.env.writer)"
export ANALYTICS_PASSWORD="$(cut -d= -f2 ops/analytics/.env.reader)"
export BFF_SECRET="$(grep '^BFF_SECRET=' .env | cut -d= -f2)"
cd backend/insightflow-app
./mvnw spring-boot:run
```

```sh
cd frontend
npm ci
npm run dev
```

Open [Vite](http://localhost:5173). Use localhost for Vite and the default Keycloak port 8180. For IntelliJ set the three exported variables in the local run configuration. Vite forwards the same health URL to [Actuator](http://127.0.0.1:8080/actuator/health). A healthy response contains only `{"status":"UP"}`. Stop each process with Ctrl+C.

## Verify changes

Run from the root. The smoke test needs Docker Compose, Bash, OpenSSL, curl and Python 3. It uses a separate Compose project and ports 18081 and 18180 by default, simulates a backend outage and removes its containers afterward.

```sh
(cd backend/insightflow-app && ./mvnw verify)
(cd frontend && npm ci && npm run verify)
./ops/scripts/smoke.sh
```

Maven checks formatting, module boundaries, the Spring context and HTTP behavior. Open `backend/insightflow-app/target/site/jacoco/index.html` for coverage. Run `./mvnw spotless:apply` in the application directory to format Java. Frontend checks cover types, lint, formatting, component tests and the production build.

The [CI workflow](.github/workflows/ci.yml) runs both builds in parallel before the smoke test. See the [F001 record](docs/features/F001-project-foundation.md) for design decisions and manual acceptance.

## Synthetic analytics database

The root [compose.yaml](compose.yaml) starts the frontend, backend and Keycloak by default. The `analytics` profile adds PostgreSQL. The `setup` profile includes PostgreSQL and the one-off Flyway job. By default both database services use an internal network with no published ports. The backend uses separate pools for the read-only `analytics` source and the `insightflow_app` history database. The writer cannot connect to the source and the reader cannot connect to application history.

Use the helper from the repository root to supply the database password and target only the analytics services. It works without the application’s `.env`. Keep the generated, ignored `ops/analytics/.env.dataset` with the database volume. If that file goes missing, restore the original password file before migration. Generating a new password cannot change credentials on an initialized volume.

```bash
./ops/scripts/analytics.sh migrate  # Start PostgreSQL and apply pending migrations
./ops/scripts/analytics.sh setup    # Migrate and replace the demo rows
./ops/scripts/analytics.sh verify   # Check the current dataset
./ops/scripts/analytics.sh stop     # Stop only PostgreSQL and retain its volume
```

**Both `setup` and `test` replace all rows in the eight demo tables.** Run `./ops/scripts/analytics.sh test` to verify two complete migration and seed cycles. The root project uses a new volume. If you ran the former standalone project, its volume remains separate. Run setup once to recreate the synthetic data.

See [F003](docs/features/F003-synthetic-analytics-dataset.md) for expected results and metric definitions.

## Schema discovery

With the demo credentials configured, run these commands from the root. Migration preserves existing rows and creates a private, ignored `ops/analytics/.env.reader`. Application credentials live in `ops/analytics/.env.writer`. Both files go to the backend. The PostgreSQL owner password stays outside the backend. Recreate the backend after changing it.

```sh
./ops/scripts/analytics.sh migrate
docker compose up -d --build --wait
```

Sign in as `admin`. Open [/api/v1/admin/schema](http://127.0.0.1:8081/api/v1/admin/schema) on the same origin. Expect eight tables and a content version. See the [manual checks](docs/features/F004-database-connectivity-schema-discovery.md#manual-checks) for refresh and recovery.

For native Spring Boot, run the following in the same shell before the normal backend start. The extra Compose network publishes PostgreSQL on loopback port 55432. Run the normal migration command again to return to internal networking.

```sh
NATIVE_ANALYTICS=1 ./ops/scripts/analytics.sh migrate
export APP_PASSWORD="$(cut -d= -f2 ops/analytics/.env.writer)"
export ANALYTICS_PASSWORD="$(cut -d= -f2 ops/analytics/.env.reader)"
```

Run `./ops/scripts/test-discovery.sh` with Docker and Java 25 for the isolated PostgreSQL integration suite. It creates a disposable Compose project using loopback port 55439 (override with `TEST_ANALYTICS_PORT`) and removes its volume on exit.

## Conversation memory

Ask the first monthly revenue example, then reply “Compare that with the same period last year.” The chart aligns corresponding months and the table shows the original dates for both periods. Reply “Karnataka instead” to change the shipping state on the base trend. Expand an earlier question to inspect the saved answer. **New conversation** starts with no analytical context.

Each conversation accepts one active analysis. If a second tab changes the thread, review the latest answer before retrying your reply. See the [F011 manual checks](docs/features/F011-conversation-memory-and-follow-ups.md#manual-acceptance).

## Workspace checks

From the repository root with Docker, Node.js and Chrome installed, run the following.

```sh
(cd frontend && npm ci)
BROWSER_TEST=1 ./ops/scripts/smoke.sh
```

The disposable Compose project uses ports 18081 and 18180, generated credentials, its own PostgreSQL volume and a delayed test-only model fixture. Playwright signs in through Keycloak and exercises the workspace through Nginx. The script removes the isolated project and volume when finished. Normal application builds exclude the fixture.

## Query validation and execution

The [F007 Java API](docs/features/F007-query-validation-and-read-only-execution.md) accepts a structured plan from F006 under an analyst identity. Run `./ops/scripts/test-discovery.sh` to test both queries against the isolated PostgreSQL fixture without a model key.

| Backend setting | Default | Purpose |
| --- | --- | --- |
| `ANALYTICS_STATES` | `MAHARASHTRA,KARNATAKA` | Shared analyst shipping states |
| `ANALYTICS_POOL_SIZE` | `3` | Connections shared by discovery and execution |
| `ANALYTICS_STATEMENT_TIMEOUT_MS` | `3000` | PostgreSQL statement timeout inside each execution transaction |
| `ANALYTICS_BATCH_SIZE` | `500` | JDBC fetch size and maximum rows per callback |

Set these in the backend process environment. Pool wait and socket timeouts remain four and five seconds respectively. A slow callback holds a connection until it returns. Consume each batch promptly and discard provisional results if execution fails.

## Gemini chat integration

Normal verification uses deterministic fixtures. Live access is opt-in. To check the real adapter, set `GEMINI_API_KEY` in your shell or add one unquoted `GEMINI_API_KEY=...` line to the ignored root `.env`. Keep `.env.example` blank. Run from the root with Java 25.

```sh
./ops/scripts/test-gemini.sh
```

For the [F009 full-schema planner](docs/features/F009-schema-rag.md) and the F006 monthly net revenue question, run `./ops/scripts/test-gemini.sh planning` from the repository root. The helper exports the key for Maven. Running Maven directly requires the key already exported in the same shell. The planning test checks Maharashtra and June through November 2026.

This uses Gemini API quota. The default test enables AI in an isolated Spring context, sends “Show sales in Maharashtra” and expects a typed region of Maharashtra. Look for `outcome="SUCCESS"` and a passing test. The helper reads only the API key from the file. The normal backend requires explicit `AI_ENABLED=true` and an exported `GEMINI_API_KEY` to enable the client. Set `AI_MODEL` to override the default `gemini-3.5-flash-lite`. See the [F005 checks](docs/features/F005-spring-ai-integration.md#manual-checks) for offline tests and failure cases.
