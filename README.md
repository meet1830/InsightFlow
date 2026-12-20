# InsightFlow

InsightFlow is a conversational analytics project for Indian e-commerce. The React client signs in through Spring Boot and Keycloak. Redis stores Spring sessions and PostgreSQL stores team membership. See the [roadmap](docs/ROADMAP.md) for the upcoming analysis features.

## Run the demo

With Docker and the Compose plugin running, start from the repository root.

```sh
docker compose up --build
```

Open [InsightFlow](http://localhost:8081) using **localhost** so the registered redirect and session cookie match. Select **Sign in or create account**, then **Register** in Keycloak. Use a new sample address such as `visitor42@example.test`, synthetic profile details and a unique password. There is no inbox verification or password recovery in this demo. Team administrators can see the address. Successful registration grants analyst access immediately.

In a separate browser profile, sign in as `admin@example.test` with the local demo password `demo-only`. Open **Manage team**. Confirm the visitor's account ID before choosing **Make admin**. Refresh the visitor's window to see the new capability. **Remove admin access** preserves analyst access. **Remove** blocks that account, including future sign-ins. Use a disposable account for removal. See the [F003.1 checklist](docs/features/F003.1-public-registration-and-admin-promotion.md#manual-checklist).

The bootstrap administrator has management access only and stays hidden in team lists. On a fresh setup, the other local fixtures (`analyst`, `both`, `outside` and `unverified` at `example.test`) start as analysts on first sign-in with `demo-only`. New registrations use their chosen password.

**Upgrading from F003.** Compose recreates the local Keycloak container with registration enabled. PostgreSQL retains existing bound roles and removals. Unused admissions expire. Keep the same issuer and port. The demo now stores Keycloak data in a named volume, so later restarts preserve registrations and skip reimporting an existing realm.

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
