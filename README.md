# InsightFlow

InsightFlow is a conversational analytics project for Indian e-commerce. The React client signs in through Spring Boot and Keycloak. Redis stores Spring sessions and PostgreSQL stores team membership. See the [roadmap](docs/ROADMAP.md) for the upcoming analysis features.

## Run the demo

With Docker and the Compose plugin running, start from the repository root.

```sh
docker compose up --build
```

If you ran the earlier F002 demo, run `docker compose down` once before starting. This recreates the Keycloak development realm with the confidential client settings and keeps PostgreSQL data.

Open [InsightFlow](http://localhost:8081) using **localhost** so the registered redirect and session cookie match. Wait for **Available**, then select **Sign in with Keycloak**. Use a separate browser profile or fresh private window for each account. All synthetic accounts use the public demo password `demo-only`.

| Username | Expected result |
| --- | --- |
| `admin` | Manage users only |
| `analyst` | Analyze data only |
| `both` | Both capabilities |
| `outside` | Denied because the email has no membership |
| `unverified` | Denied because the email is unverified |

As `admin`, select **Manage team** and add `outside@example.test`. Sign in as `outside` in another browser profile. Refresh the team list to check the first sign-in, then remove that account and reload its browser. Access ends on the next protected request. The table above describes the initial fixtures. Team changes persist across restarts. Re-adding an email creates a new analyst account, so avoid removing the dual-role demo user unless working with a disposable database. See the [F003 checklist](docs/features/F003-team-administration.md#manual-checklist).

Analysis remains a capability label until F010. Sign out ends the app session and takes the browser through Keycloak logout. The next sign-in requires credentials. Sessions survive backend restarts while Redis is running. After 30 minutes without session activity, reload and sign in again.

Compose publishes the web app on 8081, Keycloak on 18080, Redis on 16379 and PostgreSQL on 15432, all on loopback. Set `WEB_PORT` before first startup to change the web port. The demo uses public credentials and HTTP for local testing only. Keep the `demo` profile and imported realm out of deployed environments. PostgreSQL keeps memberships in a named volume across restarts.

Try an outage in a second terminal.

1. Run `docker compose stop backend`. Select **Check now** or wait for the next 15-second poll. The page stays open and shows **Unavailable**.
2. Run `docker compose start backend`. Select **Retry** after startup. Expect **Available** again.
3. Run `curl -i http://127.0.0.1:8081/api/missing`. Expect HTTP 404 and a Problem Details body. Match its `requestId` to the `X-Request-Id` header and the JSON entry in `docker compose logs backend`.
4. Sign in, then run `docker compose stop redis`. Refresh the page. The session check should report an error and the API should return 503. Run `docker compose start redis` and check again. Demo Redis is ephemeral, so sign in again after it restarts.
5. Run `docker compose down` to stop the demo.

## Develop locally

Stop the full Compose stack first. Start just the dependencies with `docker compose up -d --wait database redis keycloak`. Use JDK 25 and Node.js 22.24.0 with npm. The Maven wrapper downloads Maven on first use. Run these commands from the root in separate terminals.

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

## Verify changes

Run from the root. Backend tests require Docker for Testcontainers. The smoke test needs Docker Compose, Bash, curl and Python 3. It uses a separate Compose project and ports 18081, 25432, 26379 and 28080 by default, simulates a backend outage and removes its containers afterward.

```sh
(cd backend/insightflow-app && ./mvnw verify)
(cd frontend && npm ci && npm run verify)
./scripts/smoke.sh
```

Maven checks formatting, module boundaries, the Spring context and HTTP behavior. Open `backend/insightflow-app/target/site/jacoco/index.html` for coverage. Run `./mvnw spotless:apply` in the application directory to format Java. Frontend checks cover types, lint, formatting, component tests and the production build.

The [CI workflow](.github/workflows/ci.yml) runs both builds in parallel before the smoke test. See the [F001 record](docs/features/F001-project-foundation.md) for design decisions and manual acceptance.
