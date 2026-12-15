# InsightFlow

InsightFlow is a conversational analytics project for Indian e-commerce. The first milestone checks connectivity between a React client and a Spring Boot backend. Authentication, data and model integration are planned in [the roadmap](docs/PROGRESS.md).

## Run the demo

With Docker and the Compose plugin running, start from the repository root.

```sh
docker compose up --build
```

Open [System status](http://127.0.0.1:8081). Expect **Available** after startup. Nginx serves the client and forwards `GET /api/health` to Spring Boot. Only the web port is published. Set `WEB_PORT` in an optional local `.env` if 8081 is taken. No database, API keys or environment file are required.

Try an outage in a second terminal.

1. Run `docker compose stop backend`. Select **Check now** or wait for the next 15-second poll. The page stays open and shows **Unavailable**.
2. Run `docker compose start backend`. Select **Retry** after startup. Expect **Available** again.
3. Run `curl -i http://127.0.0.1:8081/api/missing`. Expect HTTP 404 and a Problem Details body. Match its `requestId` to the `X-Request-Id` header and the JSON entry in `docker compose logs backend`.
4. Run `docker compose down` to stop the demo.

## Develop locally

Use JDK 25 and Node.js 22.24.0 with npm. The Maven wrapper downloads Maven on first use. Run these commands from the root in separate terminals.

```sh
cd backend/insightflow-app
./mvnw spring-boot:run
```

```sh
cd frontend
npm ci
npm run dev
```

Open [Vite](http://localhost:5173). Vite forwards the same health URL to [Actuator](http://127.0.0.1:8080/actuator/health). A healthy response contains only `{"status":"UP"}`. Stop each process with Ctrl+C.

## Verify changes

Run from the root. The smoke test needs Docker Compose, Bash, curl and Python 3. It uses a separate Compose project and port 18081 by default, simulates a backend outage and removes its containers afterward.

```sh
(cd backend/insightflow-app && ./mvnw verify)
(cd frontend && npm ci && npm run verify)
./scripts/smoke.sh
```

Maven checks formatting, module boundaries, the Spring context and HTTP behavior. Open `backend/insightflow-app/target/site/jacoco/index.html` for coverage. Run `./mvnw spotless:apply` in the application directory to format Java. Frontend checks cover types, lint, formatting, component tests and the production build.

The [CI workflow](.github/workflows/ci.yml) runs both builds in parallel before the smoke test. See the [F001 record](docs/features/F001-project-foundation.md) for design decisions and manual acceptance.
