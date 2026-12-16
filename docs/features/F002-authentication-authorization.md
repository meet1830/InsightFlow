# F002 Authentication and authorization

**Done** · V0.1 Core · [Requirements](../REQUIREMENTS.md#3-v01-core) · [F001 foundation](F001-project-foundation.md)

## Goal and dependencies

Let users sign in and out, protect the workspace and prove that changing a conversation ID cannot reveal another analyst's data. Reuse F001's Spring MVC application, React shell, same-origin proxies, Problem Details and request IDs. No application database required.

On 2026-12-15 the developer explicitly approved the BFF recommendations and requested implementation. Keeping OAuth tokens on the server fits our same-origin proxies and future browser streaming.

## Approved design

1. Run Keycloak locally via Compose with reproducible realm setup and locally supplied credentials. Use Spring Security OAuth2 Login as a confidential OpenID Connect client with authorization code and PKCE. Proxy login and callback paths through both web entry points. Configure explicit redirect URLs for each mode and verify issuer reachability from browser and backend.
2. Keep tokens and sessions in the Spring process. Give the browser an HttpOnly, SameSite=Lax session cookie with Secure under HTTPS. Require CSRF protection for state changes including POST logout. Invalidate the local session before redirecting to Keycloak for sign-out. Use a 30-minute idle timeout. Restart requires a new app session. Role changes take effect on fresh login.
3. Expose the verified issuer and subject as the internal user key through identity.api. Map only recognized application roles. Enforce role checks in application services and look up conversations by both ID and authenticated owner. Never accept owner or role from the request.
4. Seed two analysts and one administrator in the demo. Analyst grants workspace and own conversation access. Administrator grants a protected administration landing page with a server-checked summary. Neither role implies the other. A dual-role user retains the ownership restriction. Users without either role can sign out but have no feature access.
5. Use read-only in-memory conversation summaries for the demo and deterministic tests. Replace storage in F011 while retaining ownership tests. Limit the React workspace to identity, permitted navigation, sample conversation access and sign-out.

## Alternatives and trade-offs

- A React OIDC client with bearer JWTs and a Spring resource server suits independent API clients. It adds browser token lifecycle handling. The existing same-origin proxies and single backend favor server sessions, which require CSRF handling and a scaling plan if replicas arrive.
- Local Spring accounts simplify startup but introduce application password management and defer exercising real provider redirects. Keycloak adds a dependency even for native login.
- Implicit analyst access for administrators simplifies demos but grants extra data access. Independent grants let us test least privilege directly.
- Test-only ownership fixtures avoid demo data in the running app but leave no manual ID substitution exercise. Persistent history would pull F011 forward.

## Acceptance and verification plan

| Exercise | Expected result |
| --- | --- |
| Open a protected route anonymously, then sign in through each proxy | Sign-in appears without private content. GET /api/v1/me returns 401 before login and safe identity and roles after login. Refresh retains the session. |
| Cancel login or stop the provider | Recoverable failure without private data, credentials or tokens in errors or application logs. |
| Call GET /api/v1/admin/summary as analyst and administrator | 403 and 200 respectively. Administrator alone receives 403 on analyst endpoints. Direct service tests enforce the same policy. |
| GET /api/v1/conversations/{id} as its analyst owner, then another analyst | Owner gets 200. Foreign and unknown IDs yield indistinguishable 404 errors. A dual-role non-owner also gets 404. |
| Omit CSRF token on logout, then submit valid logout | First request gets 403. Valid logout clears private UI state, invalidates the old session and ends provider sign-in when available. Expired sessions return the UI to sign-in on the next protected request. |
| Repeat F001 checks | Public health, outage recovery and missing-route 404 remain intact. API denials use Problem Details and matching request IDs without HTML redirects. |

Run Maven verification with Spring Security Test, frontend verification with mocked session responses and Compose smoke checks. Verify real provider redirects and logout separately in both modes.

## Exclusions

Defer analytics UI to F008, persistent conversation memory to F011, service authentication to F031, tenant isolation to F016 and viewer/report permissions to F018. Exclude account management screens, source editing, shared session storage and external bearer clients from F002.

## Implementation walkthrough

Start with [setup and account names](../../README.md#run-the-demo). The local realm imports stable user IDs and a confidential client. The two analyst IDs also key the temporary read-only summaries. Keep those IDs aligned until F011 replaces the fixtures. The browser uses the public issuer on port 8180. In Compose, only the token and signing-key requests use Docker DNS.

1. Session.tsx requests GET `/api/v1/me`. A 401 shows sign-in. The login link navigates to `/api/login/keycloak`. Spring Security creates the PKCE challenge, validates the callback at `/api/callback/keycloak` and stores OAuth credentials in the HTTP session.
2. SecurityConfig maps recognized ID token roles. The profile contains username, roles and a CSRF token. The HttpOnly session cookie is scoped to `/api`. The public health poll omits credentials. React Context controls navigation.
3. Conversations requires ANALYST even on direct service calls. The service scopes the list to the current issuer and subject before comparing the requested ID. Administration separately requires ADMIN. Problems and RequestLogFilter preserve the request ID for failures inside and outside MVC.
4. POST `/api/logout` checks CSRF and invalidates the local session. The browser then goes to Keycloak with a client ID and registered return URL. Confirm there to clear SSO. This avoids putting an ID token in the redirect URL.

## Verification on 2026-12-15

- Backend `./mvnw -B -ntp clean spotless:apply verify` passed 10 tests including ArchUnit, role mapping, service authorization, scoped reads, CSRF and HTTP errors. Spotless and JaCoCo completed. An early MockMvc admin test lost its mock authentication between calls. Explicit per-request users fixed the fixture.
- Frontend `npm run verify` passed type checking, lint, formatting, 11 tests and production build. Native Strict Mode initially issued concurrent profile requests and logout intermittently returned 403. Sharing the initial profile promise fixed the race. A regression test covers effect replay.
- `./scripts/smoke.sh` passed after bounding Nginx health timeouts. The first outage check timed out. The repeat covered public health, anonymous 401, PKCE redirect, missing route, request logs, outage and recovery. The subsequent UI fix was verified in the rebuilt Compose demo.
- Headless Chrome against real Keycloak passed all three users twice through native Vite and once through Compose after the fix. For conversations 101, 102 and admin summary respectively, Alice received 200/404/403, Bob 404/200/403 and admin 403/403/200. Every logout returned the profile to 401. A rejected native callback redirected to /?login=failed.
- Reviewed changed files and verified .env is ignored. Local Git whitespace check passed. Hosted CI has no remote. The full 30-minute idle wait and a real provider outage were not exercised.

## Layout review on 2026-12-16

Each top-level class has its own file. The service and controller share package-private ConversationSummary. Profile remains nested in IdentityController because it belongs to that endpoint alone. The api packages expose Java contracts to other modules. MVC controllers implement the HTTP interface within internal.

The shared realm and scripts moved to ops/keycloak and ops/scripts. After the move, `./mvnw -o -B -ntp clean spotless:apply verify` passed, including ArchUnit. Shell syntax, credential generation and overwrite protection in a temporary directory, Compose configuration and the resolved read-only realm mount passed. Docker Desktop was manually paused, so the relocated smoke test could not run. The earlier successful run used the original paths.

## Manual acceptance

The developer confirmed correct behavior and accepted F002 on 2026-12-16. The following steps remain available for repeat testing.

- Open the [Compose demo](http://127.0.0.1:8081) and visit /workspace/101 signed out. Expect sign-in without private content. Check that /api/v1/me returns 401 with a request ID.
- Sign in as alice using ALICE_PASSWORD from the root .env. Open the monthly revenue sample and refresh. Expect the same title at /workspace/101. Check the session cookie is HttpOnly and the profile has no OAuth tokens.
- Change 101 to 102 and then 999. Both show Conversation not found. Visit /api/v1/admin/summary and expect 403.
- Sign out and confirm in Keycloak. Refresh /api/v1/me and expect 401. Sign in as bob and verify 102 opens while 101 returns 404.
- Sign out fully and sign in as admin. Expect the administration summary. Check /api/v1/conversations returns 403.
- Failure experiment while signed out — visit /api/callback/keycloak?error=access_denied&state=cancelled. Expect the sign-in retry message and no authenticated session.
- Repeat sign-in and sign-out through [Vite](http://localhost:5173) using the native README steps. Report acceptance or changes.

## Learning handoff

A server session keeps OAuth tokens out of React and supports same-origin streaming. The costs are CSRF protection, per-process state and stale grants until reauthentication. Local restart drops sessions. An active Keycloak SSO session can authenticate again. A future replicated deployment needs a session strategy. Local HTTP and Keycloak development mode are unsuitable for production.

Interview question — Why is an ANALYST role check insufficient for GET /api/v1/conversations/101, and how would you preserve the same ownership guarantee when replacing the fixture with SQL?
