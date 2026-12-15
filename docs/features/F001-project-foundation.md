# F001 Project foundation

**Done** · V0.1 Core · [Requirements](../REQUIREMENTS.md#3-v01-core)

## Goal and dependencies

Make the backend and frontend reproducible from a clean checkout and verify their first HTTP interaction locally and in CI. No prior feature is required. The generated Maven backend uses Java 25, Spring Boot 4.2.0, MVC, Validation and Actuator.

The developer approved a modular monolith for V0.1 and extraction of analytics in F031 to isolate credentials and query resources after the demo works. On 2026-12-15 the developer approved the remaining CI and engineering recommendations, completing F001 design approval. The developer subsequently requested implementation.

## Approved product decisions

The developer confirmed InsightFlow and Indian e-commerce analytics. The domain supports regional permissions, returns and realistic revenue calculations using synthetic data.

## Approved repository and backend decisions

The developer approved the monorepo and backend recommendations. The developer also approved grouping backend applications under `backend/`.

- Initialize Git at the InsightFlow root with independent backend and frontend builds. Keep documentation, CI and shared local setup at the root. Separate repositories would require coordination for changes spanning the API and UI.
- Keep the Maven wrapper scripts, `.mvn/` and POM together in the application directory. Align the root `.gitattributes` wrapper rule during implementation.
- Use ports and adapters where business complexity warrants them. Keep simple features lightweight.
- Use one Maven module and one Spring Boot application in V0.1. Group code by business capability under `com.meetmehta.insightflow`. Introduce packages as features arrive. Maven submodules offer compile-time isolation at the cost of more build configuration.
- Expose cross-module contracts in each capability's `api` package. Keep implementation classes under `internal`. Use ArchUnit tests in Maven verification to reject dependency cycles and imports of another module's internals. Spring Modulith is an alternative if we need broader module testing and documentation conventions.
- The analysis workflow coordinates planning and execution. It passes a structured plan and trusted access context to `analytics.api`. Analytics owns validation, SQL generation, schema discovery and restricted database access. Keep persistence entities, Spring AI types and future gRPC classes out of the contract. In F031 a client adapter can implement the same Java interface.

## Approved application layout

Use `backend/insightflow-app/` for the current application, with `backend/analytics-service/` in F031 and `backend/reporting-worker/` in F019. This keeps backend deployables together at the cost of one extra directory level. The original flat layout keeps current paths shorter but uses `backend/` for just one of three backend processes. Keep `frontend/` at the root and introduce `contracts/proto/` in F031. No parent POM is needed for F001. Create each directory when its application arrives.

## Approved frontend

The developer approved React, TypeScript and Vite with Tailwind CSS and shadcn/ui. The authenticated workspace relies on browser interactions and streaming. A client-rendered application keeps Spring Boot as the only application server.

## Approved local infrastructure

The developer approved Docker, Docker Compose and Nginx in F001. Use multi-stage builds, non-root containers, explicit image versions, health checks and graceful shutdown. Keep build contexts small with .dockerignore files. Use environment variables and add Spring profile overrides only when settings differ.

- For daily development, run Spring Boot from IntelliJ or the Maven wrapper on localhost:8080 and Vite on localhost:5173. This keeps Java debugging and frontend hot reload available without Docker in F001.
- For demos and smoke tests, use a root `compose.yaml` and per-application Dockerfiles. Run `docker compose up --build` to start Spring Boot and Nginx serving the built frontend. Publish only the web entry point at 127.0.0.1:8081. A native-only setup would avoid maintaining a second proxy configuration but leave container startup untested.
- In both modes the browser requests `/api/health`. Vite and Nginx forward that exact path to Spring Boot's `/actuator/health`. Expose only overall status. Verify both routes and make sure the UI can load during a backend outage.
- Provide working defaults without a required .env file. Keep local overrides out of Git. Add dependency containers as features require them.

## Approved CI and engineering standards

Use one GitHub Actions workflow on pull requests and pushes to main. Run backend and frontend checks in parallel, then a Compose smoke test. This saves container builds on failing changes at the cost of a longer successful run. Use read-only repository access, bounded waits and cleanup even on failure. No deployment or live model calls.

- Backend — run `./mvnw verify` with Java 25. Check formatting with Spotless, generate JaCoCo coverage reports, run JUnit, AssertJ and MockMvc tests for health and error responses, verify application startup and enforce ArchUnit rules as feature packages appear. Include a failing fixture to prove boundary checks work even with few modules.
- Frontend — pin Node and commit the npm lockfile. Run `npm ci`, strict TypeScript checks, ESLint, Prettier checks, Vitest with React Testing Library and the production build. Use native fetch and cover loading, success, malformed responses, downtime and retry.
- Integration — build both images and verify the UI entry page and proxied health JSON. Stop the backend, confirm the UI page stays available and the proxy reports failure, then restart and verify recovery. HTTP smoke tests complement component tests. Manually check both modes in a browser until browser automation arrives.
- Use feature branches and Conventional Commits. Prefer constructor injection, thin controllers, records for DTOs, typed configuration and manual mapping. Start without Lombok. Use BigDecimal for money, Instant for timestamps and LocalDate with an explicit business timezone for business dates.
- Version business APIs under `/api/v1`, keep health unversioned and return resource-specific success responses. Centralize Spring exception handling with error codes and request IDs. Use SLF4J and Logback with JSON logs in containers.
- HTTP and operations — use Problem Details for Spring API errors. Handle non-JSON proxy failures in the UI. Return a generated request ID and include it in structured request logs with method, route, status and duration. Omit bodies, credentials and query strings. Verify HTTP metrics through Micrometer without publishing management endpoints.
- Keep local checks reproducible in the README. Require behavior and failure coverage without a global percentage threshold. Revisit browser automation in F013.

## Scope and acceptance criteria

1. A clean checkout can follow documented prerequisites, configuration and commands to start both applications. No database or model credentials are required.
2. The UI shows backend health through the proxy. Stopping the backend shows an unavailable state and retry succeeds after restart.
3. A missing API route returns a consistent Problem Details response without a stack trace. Tests verify the response and the UI failure path.
4. Structured logs and basic HTTP metrics show a health request locally. Public health output omits internal details.
5. Documented local checks and CI cover both builds, package boundaries and the smoke test. Record actual outcomes separately.

Identity, persistence, model integration, analytics execution and gRPC infrastructure belong to later features. Revisit OpenAPI generation when the first application endpoints exist.

## Implementation and verification

The Spring application and wrapper now live together under `backend/insightflow-app`. The platform package assigns a request ID, logs route templates and handles MVC errors. Actuator provides health and Micrometer instruments requests. The React page uses a local shadcn-style Button, a five-second timeout and a 15-second poll. A failed probe allows immediate retry. Docker DNS resolution at request time keeps the static page available through backend restarts.

Local checks on macOS arm64, JDK 25 and Node 22.24.0 on 2026-12-15

| Check | Result |
| --- | --- |
| `./mvnw -B -ntp clean verify` | Passed four tests including a deliberately invalid dependency fixture, ArchUnit, HTTP errors, health and metrics. Spotless passed and JaCoCo generated a report. |
| `npm ci && npm run verify` | Passed four component cases, strict type checks, ESLint, Prettier and production build. npm reported zero vulnerabilities. |
| Native packaged Spring application and Vite | Headless Chrome rendered Available. HTTP checks confirmed status-only JSON and a 404 with matching request IDs. |
| `./scripts/smoke.sh` | Passed both builds, Nginx page and health, API error, JSON log fields, backend outage and recovery. Test containers removed. |
| Workflow | YAML parsed and component commands verified locally. Hosted GitHub Actions skipped because no remote is configured. |

The first Spring test detected extra health groups. Disabling unused probes restored the exact contract. The first Compose probe assumed curl existed in the runtime. The replacement uses Bash TCP support in the selected Temurin image. Recheck this dependency if changing base images. npm 10 failed while resolving a Vitest upgrade, so npm 11 updated the lockfile. Clean installation with npm 10 then passed. The review covered the new file inventory, build inputs, proxy paths and ignored outputs. Git has no previous commit to compare against.

## Manual acceptance

On 2026-12-15 the developer confirmed F001 worked as expected in manual testing and explicitly accepted it. Hosted CI remains unverified until a GitHub remote is configured.

Follow the [README](../../README.md) for commands and prerequisites.

- [x] Start both native processes and confirm Available at localhost:5173.
- [x] Start Compose and confirm Available at 127.0.0.1:8081. Check that /api/health returns only the overall status.
- [x] Stop the Compose backend and check that the screen stays visible and reports Unavailable. Restart and retry successfully.
- [x] Inspect /api/missing. Match the 404 Problem Details request ID with the response header and backend log. Confirm no stack trace reaches the browser.
- [x] Stop the demo and report acceptance or changes.

## Learning handoff

Trace a click from App.tsx through Vite or Nginx to Actuator, then inspect RequestLogFilter and the Micrometer assertion. A single relative URL simplifies the client, while two proxy configurations require independent checks. The smoke test checks HTTP behavior and component tests check rendering. Full browser automation remains planned for F013.

Interview question — Why can a healthy static frontend show an unavailable backend, and how would you distinguish a proxy routing failure from a Spring application failure using the HTTP response and request logs?
