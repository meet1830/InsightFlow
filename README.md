# InsightFlow

InsightFlow is a conversational analytics project for Indian e-commerce. The React client signs in through Spring Boot and Keycloak. Redis stores Spring sessions and PostgreSQL stores team membership, shared definitions and each analyst's private answer history. Ask a question, inspect the validated SQL behind the answer, revise the analysis and export a private PDF.

**Visiting a running instance?** Register or sign in. The server supplies Gemini access. You never need a personal API key. Use synthetic questions only. Questions and relevant business context can reach Gemini, and glossary edits are shared.

[5–10 minute walkthrough](docs/RELEASE.md) · [Architecture and API](docs/RELEASE.md#architecture) · [Measured results](docs/RELEASE.md#evidence) · [Roadmap](docs/ROADMAP.md)

## Run the demo

For a fresh checkout, install Docker with Compose and run these commands from the repository root. For live answers, the operator first copies `.env.example` to `.env` if absent and sets `GEMINI_API_KEY` there. Preserve any existing configuration. Without a key the app starts but model requests are unavailable. The local stack uses public test passwords and HTTP. Keep it on loopback.

```sh
docker compose up --build --wait
curl -fsS http://localhost:8081/api/health  # expect {"status":"UP"}
```

Open [InsightFlow](http://localhost:8081) using **localhost** so the registered redirect and session cookie match. Select **Sign in or create account**, then **Register** in Keycloak. Use a new sample address such as `visitor42@example.test`, synthetic profile details and a unique password. There is no inbox verification or password recovery in this demo. Team administrators can see the address. Successful registration grants analyst access immediately.

The workspace opens on a new conversation. Press Enter to send and Shift+Enter for a new line. The header toggles navigation and offers **System**, **Light** and **Dark** appearance. Open your name at the bottom of the drawer for profile details and sign-out. Existing sessions without a display name show **Account** until a fresh login supplies a name. See the [workspace walkthrough](docs/features/F024-email-delivery.md#workspace-manual-checklist).

In a separate browser profile, sign in as `admin@example.test` with the local demo password `demo-only`. Open **Manage team**. Confirm the visitor's account ID before choosing **Make admin**. Refresh the visitor's window to see the new capability. **Remove admin access** preserves analyst access. **Remove** blocks that account, including future sign-ins. Use a disposable account for removal. See the [F003.1 checklist](docs/features/F003.1-public-registration-and-admin-promotion.md#manual-checklist).

The bootstrap administrator has management access only and stays hidden in team lists. On a fresh setup, the other local fixtures (`analyst`, `both`, `outside` and `unverified` at `example.test`) start as analysts on first sign-in with `demo-only`. New registrations use their chosen password.

**Upgrading from F003.** Compose recreates the local Keycloak container with registration enabled. PostgreSQL retains existing bound roles and removals. Unused admissions expire. Keep the same issuer and port. The demo now stores Keycloak data in a named volume, so later restarts preserve registrations and skip reimporting an existing realm.

Select **Shared glossary** to search and maintain definitions. All analysts can edit or delete any entry. Use synthetic examples only. See the [two-analyst walkthrough](docs/features/F011-shared-glossary.md#manual-checklist). Include the complete term name in your question. Try the [definition retrieval walkthrough](docs/features/F012-definition-retrieval.md#manual-checklist).

Sign out ends the app session and takes the browser through Keycloak logout. The next sign-in requires credentials. Sessions survive backend restarts while Redis is running. After 30 minutes without session activity, reload and sign in again.

Compose publishes the web app on 8081, Keycloak on 18080, Redis on 16379 and PostgreSQL on 15432, all on loopback. Set `WEB_PORT` before first startup to change the web port. The demo uses public credentials and HTTP for local testing only. Keep the `demo` profile and imported realm out of deployed environments. PostgreSQL keeps memberships in a named volume across restarts.

Try an outage in a second terminal.

1. Run `docker compose stop backend`. While signed in, choose **Refresh history** to trigger a request. Returning to the tab may also trigger a session check. The status pill above the account in the navigation drawer shows **Server unavailable**.
2. Run `docker compose start backend`. Select **Retry** after startup or wait for automatic recovery. Expect **Connected** again. If a session check failed, verify access again with **Check session** if needed. The pill shows last known connectivity. An idle connected tab does not poll, and the indicator does not test Gemini.
3. Run `curl -i http://127.0.0.1:8081/api/missing`. Expect HTTP 404 and a Problem Details body. Match its `requestId` to the `X-Request-Id` header and the JSON entry in `docker compose logs backend`.
4. Sign in, then run `docker compose stop redis`. Refresh the page. The session check should report an error and the API should return 503. Run `docker compose start redis` and check again. Demo Redis is ephemeral, so sign in again after it restarts.
5. Run `docker compose down` to stop the demo.

## Develop locally

See the [frontend contributor guide](frontend/README.md) for feature boundaries, styling, tests and a walkthrough of a follow-up request.

Stop the full Compose stack first. Start just the dependencies with `docker compose up -d --wait database redis keycloak && docker compose run --rm provision`. Use JDK 25 and Node.js 22.24.0 with npm. The Maven wrapper downloads Maven on first use. Run these commands from the root in separate terminals.

```sh
cd backend/insightflow-app
./mvnw spring-boot:run -Dspring-boot.run.profiles=demo
```

```sh
cd frontend
npm ci
npm run dev
```

Open [Vite](http://localhost:5173). Vite forwards the same health URL to [Actuator](http://127.0.0.1:8080/actuator/health). A healthy response contains only `{"status":"UP"}`. Stop each process with Ctrl+C and run `docker compose down` from the root.

## Analytics demo

Full Compose startup runs the one-shot `provision` service automatically. A successful exit is expected. It initializes eight synthetic tables on first use. The [V2 seed](infra/analytics/V2.sql) contains 25,000 orders across six states. An older seed stops provisioning until you explicitly rebuild it. Subsequent starts reuse the data. The application and analytics databases share PostgreSQL 17. Only the provisioning job needs the database administrator. The backend uses `insightflow_app` for Flyway and JPA and `analytics_reader` for Spring JDBC.

For a non-demo backend, provision these roles and databases independently. Configure `DB_URL`, `DB_PASSWORD`, `ANALYTICS_URL` and `ANALYTICS_PASSWORD`. Keep the demo credentials and setup scripts local. For local development with a custom host database port, override both JDBC URLs.

Inspect the demo from the repository root with the database running.

```sh
docker compose exec database psql -U analytics_reader -d insightflow_analytics -c 'SELECT id, created_at FROM orders ORDER BY created_at DESC, id DESC LIMIT 5'
```

Expect IDs 6993, 6943, 16476, 22972 and 12460. For an older demo, finish active investigations first. The following opt-in upgrade **replaces the eight analytics tables and discards local edits to them**. Run it only on disposable synthetic data. It preserves accounts, glossary and conversation history. Saved answers keep their original results and SQL. Retrying a question uses the new schema and data.

```sh
docker compose stop backend
docker compose up -d --wait database
docker compose run --rm provision psql -h database -U insightflow -v rebuild=1 -f /fixtures/setup.sql
docker compose up -d --build --wait
```

Verify the [guided questions](docs/RELEASE.md) independently with the read-only role.

```sh
docker compose exec -T database psql -U analytics_reader -d insightflow_analytics -v ON_ERROR_STOP=1 < infra/analytics/reference.sql
```

See the historical [F004 checklist](docs/features/F004-analytics-source-and-fixtures.md#manual-checklist) for access checks and reference values. The [F005 walkthrough](docs/features/F005-schema-discovery.md#manual-checklist) shows how to inspect automatic schema refresh in the backend debugger.

## Verify changes

Run from the root. Backend tests require Docker for Testcontainers. The smoke test needs Docker Compose, Bash, curl and Python 3. It uses a separate Compose project and ports 18081, 35432, 36379 and 38080 by default, simulates a backend outage and removes its containers afterward.

```sh
(cd backend/insightflow-app && ./mvnw verify)
(cd frontend && npm ci && npm run verify)
./scripts/smoke.sh
```

Maven checks formatting, module boundaries, the Spring context and HTTP behavior. Open `backend/insightflow-app/target/site/jacoco/index.html` for coverage. Run `./mvnw spotless:apply` in the application directory to format Java. Frontend checks cover types, lint, formatting, component tests and the production build.

The [CI workflow](.github/workflows/ci.yml) runs both builds in parallel before the smoke test. See the [F001 record](docs/features/F001-project-foundation.md) for design decisions and manual acceptance.

## Gemini model integration

The internal [F006 gateway](docs/features/F006-model-integration.md) uses Spring AI. Compose forwards `GEMINI_API_KEY` from the ignored root `.env` to the backend. For direct Java runs, export it in the process environment. Use synthetic inputs only. Live requests are enabled by default. An absent key or `MODEL_ENABLED=false` leaves startup available and returns `UNAVAILABLE` on a model request. Startup makes no Gemini request.

Set `MODEL_TEXT` and `MODEL_EMBEDDING` in the root `.env` using [.env.example](.env.example) as a guide. After active investigations finish, run `docker compose up -d --no-deps --force-recreate backend` to apply the changes without rebuilding. For direct Java runs, set both environment variables in your shell or IDE and restart the backend. The embedding ID is reserved for future use. The question workspace uses the text model.

[F018 SQL correction](docs/features/F018-sql-correction.md) permits one new generation after selected SQL failures. Each generation can send the same Gemini request up to five times on HTTP 5xx, waiting 0.5, 1, 2 and 4 seconds within the configured transport timeout (15 seconds by default). Retries can consume extra quota. HTTP 429 and other client errors stop immediately.

From `backend/insightflow-app`, run `./mvnw -Dtest=GeminiGatewayTest test` for local fixtures. With the key exported, `./mvnw -Dtest=GeminiLiveIT test` starts one live generation using the default text model and a synthetic T-shirt description. This consumes quota. Expect a SUCCESS log with duration and token counts when reported. Normal verification excludes live tests.

[F007 SQL generation](docs/features/F007-sql-generation.md#manual-checklist) uses the current catalog and one model call to produce an unvalidated SQL candidate, definition references or a clarification. Run `./mvnw -Dtest=SqlGeneratorTest test` for offline examples. The separate `./mvnw -Dtest=SqlGenerationLiveIT test` starts one live generation for a synthetic projection. Neither test executes generated SQL.

[F008 SQL validation](docs/features/F008-sql-validation.md#manual-checklist) checks a candidate against fresh analytics metadata, then uses PostgreSQL Parse/Describe to validate names and types without executing the query. Run `./mvnw -Dtest=SqlValidatorTest,SqlGeneratorTest,SchemaDiscoveryTest test` with Docker running. The tests use offline model fixtures.

[F009 bounded execution](docs/features/F009-bounded-execution.md#manual-checklist) runs validated reads through the restricted analytics pool. From `backend/insightflow-app` with Docker running, use `./mvnw -Dtest=QueryExecutorTest test` to check typed results, truncation, denial and timeout recovery. The workspace calls this service only after validation.

## Ask a question

Choose a table on the welcome screen or **Explore data** during a conversation. Guests can browse synthetic examples. Analysts can follow foreign keys and see live column metadata. Choose a starter, edit the text and press Enter. Choosing a suggestion alone makes no model request. Dates in the sample business run from December 2024 through November 2026. Relative analysis uses midnight on 1 December 2026 in India, so “last month” means November 2026.

Set `GEMINI_API_KEY` in the ignored root `.env` before starting Compose. Sign in as an analyst and ask “Show the latest five order IDs ordered by placement time and then ID, both descending.” Expect 6993, 6943, 16476, 22972, 12460 on V2. Expand **SQL, dates and filters** to inspect the statement and its bound values. Only use synthetic questions and data. Live requests send the question, schema metadata and matched glossary names and definitions to Gemini and consume quota.

Choose **New conversation** for a blank draft. Open a saved question from **Private history** or its bookmarked URL. **Retry** recalculates with current inputs. **Edit** lets you change the question and choose **Save and run** or **Cancel**. Use the arrows to review older versions. Every authorized submission, including failures and clarifications, stays under its original owner indefinitely. Account removal revokes access. See the [F013 manual checklist](docs/features/F013-private-history.md#manual-checklist) for access checks and offline alternatives.

Questions run in the background. Reopen a saved conversation to reconnect, or select **Cancel investigation** to stop it. **Retry** creates a new version. Run one backend instance per application database. At startup it marks unfinished versions interrupted. See the [F017 walkthrough](docs/features/F017-investigation-lifecycle.md#manual-checklist) for the API, limits and restart experiment.

Type a follow-up below the last answer or clarification and select **Send reply**. The new exchange appears below the previous one. Try “Show the latest five orders with order IDs and placement times”, then “Show the order details for the second row”. Check the original ID against the new SQL bindings. Rows are numbered across pages. For an investigation, specify “row 2 of check 1”. See the [F021 manual checklist](docs/features/F021-conversational-reanalysis.md#manual-checklist) for stale tabs and glossary changes. **Edit** and **Retry** create versions of that question. Editing a follow-up retains the context preceding it. Editing the first question starts fresh.

Use the arrows beside a question to restore its saved continuation without running another analysis. Reopening from Recent or a bookmark shows the most recently submitted path. Scroll the history pane to load older conversations automatically. Search conversations by any part of a question, including earlier versions and follow-ups. Each result opens the newest matching question on its saved branch. Clear the search field to return to Recent. Expand **SQL, dates and filters** to see highlighted SQL. Use **Show original SQL** to inspect the exact statement. See the [F024 walkthrough](docs/features/F024-email-delivery.md#manual-checklist).

See the [F014 manual checklist](docs/features/F014-clarification-and-learning-in-chat.md#manual-checklist) to review assumptions and alternatives, then try a private rule. **Use once** keeps it in the saved answer. Only **Add to glossary** or **Confirm replacement** publishes the displayed wording to other analysts.

Try “Give successful payments” and inspect the assumption that successful means captured. V2 contains 22,606 captured payments, so a request for every payment will hit the 10,000-row limit. Ask for a count to see the total. The [F015 manual checklist](docs/features/F015-analytical-correctness.md#manual-checklist) also walks through monthly revenue, return rates and product rankings with historical V1 results. The optional `./mvnw -Dtest=AnalyticalLiveIT test` in `backend/insightflow-app` requires Docker and an exported `GEMINI_API_KEY`. It makes three live requests using synthetic data.

[Charts and evidence](docs/features/F016-charts-and-evidence.md#manual-checklist) adds optional charts above the results table. Try completed order counts by year, switch between line and bar views and compare each point with the rows. Chart selection uses the saved SQL output without an extra model call.

[Adaptive investigation](docs/features/F019-adaptive-investigation.md#manual-checklist) can follow a premise check with two dependent checks. The synthetic demo sends Gemini compact aggregate observations (up to 10 rows, 8 columns and 4 KiB each). Large results stay in private history and Gemini can request a fresh aggregate within the remaining checks. Each SQL statement still has a 30-second limit and returns at most 10,000 rows. The whole version has 90 seconds including queue time and one shared SQL correction. Keep `analytics.synthetic` disabled for any non-demo source.

[Evidence-backed findings](docs/features/F020-evidence-backed-findings.md#manual-checklist) link measured values to highlighted cells in the saved tables. Check the SQL, definitions and assumptions before relying on a comparison. A failed follow-up can leave an incomplete investigation with the earlier results intact.

## Download a report

Open a saved answer and choose **Download PDF**. Keep the current response, select individual responses or include the entire visible branch. Switch versions first to export a different branch. **Customize report content** applies the same choices to every selected response. **Save PDF** exports the saved evidence in the browser, including rows beyond the visible table page. Keep downloaded files private. See the [F023 checklist](docs/features/F023-report-download.md#manual-checklist).

## AI evaluation

With Java 25 and Docker running, use these commands from `backend/insightflow-app`.

- `./mvnw -Dtest=AiEvaluationTest test` runs 12 offline scenarios and a separate double-counting control. Open `target/evaluation-offline.json`. Normal `verify` includes these tests.
- To opt into live Gemini calls, export `GEMINI_API_KEY` in the shell and run `./mvnw -Dtest=AiEvaluationLiveIT test`. This consumes quota and sends only synthetic benchmark inputs. Review `target/evaluation-live.json` for all 10 verdicts. A successful build alone says nothing about live accuracy.

Both commands use isolated test containers. Reports are replaced on each run of the same mode. See the [F022 scoring guide and manual checklist](docs/features/F022-ai-evaluation.md#manual-checklist).
