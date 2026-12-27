# F002 Identity and private access

**Done** · M1 · [R1](../REQUIREMENTS.md#r1--admit-the-team-and-keep-work-private) · Depends on [F001](F001-project-foundation.md) (Done)

Manual testing confirmed application logout left Keycloak signed in. Developer requested changes and approved a confidential BFF with S256 PKCE, Redis-backed Spring Session, provider logout, fresh authentication after expiry and fail-closed Redis outages. These replace local logout and in-memory sessions.

## Goal and limits

Let an admitted team member sign in, see their identity and available capabilities, and sign out. Give future application services a consistent way to require a current administrator or analyst and obtain a stable internal user ID for ownership checks.

F003 owns listing, granting and removing users and the end-to-end removal test. F010 introduces real analysis and private question access. Defer conversation, report and streaming checks until those resources exist. No self-registration, password storage or role-editing UI.

## Approved decisions

1. Use Spring Security OpenID Connect authorization code login with a local Keycloak container and an imported development realm. Synthetic accounts make all role combinations reproducible without personal credentials. Google would reduce local infrastructure but require external client setup and real accounts for manual checks. Keep development identities isolated from deployed configuration.
2. Spring Boot acts as the confidential OAuth client. React receives an HttpOnly, SameSite=Lax session cookie through the same origin. Require Secure cookies outside the local HTTP demo and CSRF protection for mutations. Keep access and refresh tokens server-side.
3. Spring Session stores sessions in Redis for continuity across app restarts. This adds a network dependency. If session storage fails, return 503 without a local fallback. A session expires after 30 idle minutes. Align Keycloak SSO idle timeout and request fresh credentials on every new login. Explicit logout ends the provider session too, which can affect other clients sharing SSO.
4. Introduce the application PostgreSQL database, Flyway and Spring Data JPA now. Seed development memberships once, separately from provider accounts. A configuration list would postpone the database but require replacing the access lookup in F003. Keep analytics storage separate.

## Request path and trust boundaries

- Spring Security validates the provider response. Require a verified email matching an active admission. Trim and lowercase consistently for this team, with no alias rewriting. Bind the first successful login atomically to a unique issuer and subject pair. Require that binding and matching email on later logins. Reject conflicting identities. Never create membership from login claims.
- Keep independent ADMIN and ANALYST grants in InsightFlow. Resolve active membership and current roles from PostgreSQL on each protected service operation through the identity module's public API. Accept no caller-supplied user ID or roles as authority. The extra database lookup lets a committed revocation affect the next operation. Fail closed on lookup failure. Invalidate a revoked session on detection. Never reuse a removed membership ID for a new admission.
- React reads GET `/api/v1/me` for the signed-in email and roles, clears private state on session loss and offers sign-in again. Keep public health and outage recovery from F001. Use Problem Details with request IDs for API errors. Avoid logging claims, cookies, authorization codes or callback query strings.

## Acceptance checks

1. Through both Vite and Compose, load public health and the sign-in screen. Anonymous access to the current-user API returns 401 without an HTML redirect. No additional management endpoints become public.
2. Sign in and refresh with each admitted fixture. Verify the displayed roles and call both service checks directly in automated tests. No temporary analysis or administration endpoints are needed.

| Fixture | Manage users | Analyze |
| --- | --- | --- |
| Admin only | Allow | Deny |
| Analyst only | Deny | Allow |
| Both | Allow | Allow |

3. Reject unverified, unlisted and conflicting identities without granting a usable session. Show a safe failure and allow retry. Reject an authenticated caller lacking a required role with 403 at the API boundary in tests.
4. Change a grant in a PostgreSQL integration fixture during a session. The next service call respects the change. Disable membership and verify denial. Simulate database failure and verify no protected work runs.
5. Reject logout without a valid CSRF token. Sign out normally, replay the old cookie and expect 401. Confirm another tab clears private state on its next request.

Use deterministic provider fixtures, PostgreSQL integration tests and browser checks. Preserve F001 health, error and proxy smoke coverage.

## Implementation walkthrough

1. React requests `GET /api/v1/me`. An anonymous 401 shows a sign-in link. Only an explicit click starts `/oauth2/authorization/keycloak`. Vite and Nginx forward the login and callback paths. The unversioned health poll omits credentials to avoid extending idle sessions.
2. `SecurityConfig` uses an authorization code with PKCE. Keycloak requires S256 for the confidential client. Spring generates the verifier, sends its challenge to Keycloak and authenticates the token exchange with the client secret. The browser uses the public issuer. Compose uses internal DNS for the token and signing key endpoints. The callback is fixed by configuration.
3. Spring verifies the ID token. `TeamAccess.admit` checks the verified email and locks its PostgreSQL row during first binding. Unique constraints protect the provider identity and normalized email. Only a configured administrator can occupy the single bootstrap slot. Restarting with another email cannot add a second bootstrap administrator.
4. Spring Session backs the servlet session in Redis, including the authenticated principal and authorized client. Other modules use `identity.api.Access` to require a role and get the internal membership UUID. The database lookup per operation lets an existing session observe a changed role. A missing or disabled membership ends that session. An unavailable database denies the operation with 503.
5. `SessionController` exposes email, role flags and a CSRF token. A native form posts `_csrf` to `/api/v1/logout`. Spring invalidates the Redis session and clears the cookie. `OidcClientInitiatedLogoutSuccessHandler` uses `FormPostRedirectStrategy` to submit the ID token hint to Keycloak through the browser, keeping it out of the URL. Keycloak returns to the registered `/?logout=done` page. The browser checks session state on focus. A successful logout also sends a BroadcastChannel event so other tabs immediately recheck access.

The login and logout handlers are Spring Security components. The application still owns admission, independent grants and error responses. `SessionFailureFilter` routes failures from session access before MVC to the existing service-unavailable handler. Redis stores no membership grants or analytics results.

Outside the local demo, supply `OIDC_CLIENT_SECRET`, `DB_URL`, `DB_PASSWORD`, `OIDC_ISSUER`, `WEB_ORIGIN` and initial `ADMIN_EMAIL`. Use HTTPS, the database user `insightflow` and a Keycloak confidential client named `insightflow` with the exact callback path `/login/oauth2/code/keycloak` on the web origin. Register the exact post-logout URI as well. Enable verified email claims, require S256 and set SSO idle to 30 minutes. Configure a private trusted Redis instance via Spring Data Redis connection properties, with TLS and restricted credentials. Session data includes sensitive authentication state. Do not import demo accounts. Keep development and deployed databases separate.

## Verification on 2026-12-19

- Passed `./mvnw -o -B -ntp spotless:apply verify` after resolving dependencies. All 13 tests passed with Testcontainers PostgreSQL and Redis. Updated the old local-session tests to replay actual Redis cookies, check invalidation, verify the logout form and inspect the S256 challenge. Embedded servlet configuration exercises HttpOnly cookie settings.
- Passed `npm run verify` after the earlier clean `npm ci`. All 8 frontend tests passed, including the CSRF form and cross-tab session refresh. TypeScript, ESLint, Prettier and the production build passed.
- Temporary Chrome and Playwright checks against Compose covered all five accounts, S256, roles, page reload, Keycloak logout POST, rejection of the old cookie, two-tab logout and a fresh credential prompt. The same signed-in session survived a backend restart. Measured a 1,800-second Redis TTL and shortened one test key to one second to verify expiry and a new password challenge.
- With Redis stopped, an authenticated request to `/api/v1/me` returned 503 Problem Details. After restarting ephemeral demo Redis, the old session returned 401 and fresh sign-in worked.
- Passed `./scripts/smoke.sh` with clean Compose startup, backend outage and recovery, a Redis outage during login and restored health. Vite and the packaged Java application also passed all five Chrome account checks. Temporary test stacks were stopped.
- Browser checks ran locally outside CI. The full 30-minute wait, production TLS and Redis high availability were not exercised. Local Redis has persistence disabled. Restarting Redis loses sessions.

## Manual acceptance

The developer accepted the revised F002 on 2026-12-19 and requested a local commit. The checklist below is retained for regression testing. F003 team administration is next.

### Regression checklist

- [ ] Follow the [demo setup](../DEVELOPMENT.md#run-the-demo). Open http://localhost:8081 and confirm health is available. Request `curl -i http://localhost:8081/api/v1/me` without cookies and expect 401 with a request ID.
- [ ] Use separate private sessions for `admin`, `analyst` and `both` with password `demo-only`. Compare the capability labels to the matrix and refresh. There are no analysis or management actions yet.
- [ ] Try `outside` and `unverified`. Expect a safe failure and no identity details. Close all private windows between attempts to clear provider SSO.
- [ ] Open two tabs as `both`. Sign out in one and return to the other. Expect the sign-in link. Confirm the browser visits Keycloak logout and the next sign-in requires credentials.
- [ ] Restart the backend while signed in with `docker compose restart backend`. Refresh after recovery. Expect the same signed-in identity.
- [ ] Stop Redis with `docker compose stop redis`. Refresh while signed in and expect an unavailable session, with HTTP 503 in the network panel. Run `docker compose start redis` and verify a new sign-in succeeds.
- [ ] Leave the app idle for 30 minutes. Refresh and confirm that login requires credentials.
- [ ] Follow [native setup](../DEVELOPMENT.md#develop-locally) and repeat sign-in and sign-out at http://localhost:5173.

## Learning focus

Trace one request from provider login to the service decision. Why could a valid session still belong to someone who may no longer analyze data?

References include [Spring Session Redis](https://docs.spring.io/spring-session/reference/guides/boot-redis.html), [OIDC logout](https://docs.spring.io/spring-security/reference/servlet/oauth2/login/logout.html), [Spring Security login](https://docs.spring.io/spring-security/reference/servlet/oauth2/login/index.html), [CSRF protection](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html) and [Keycloak container setup](https://www.keycloak.org/server/containers).
