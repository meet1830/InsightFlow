# F003 — Team administration

**Done** · 2026-12-19 · M1 · [R1](../REQUIREMENTS.md#r1--admit-the-team-and-keep-work-private) · Depends on [F002](F002-identity-and-private-access.md) (Done)

## Goal and boundaries

An administrator can see who has access, admit an analyst by email and revoke membership from the browser. Keycloak still verifies identity. InsightFlow controls access. No account provisioning, invitation email, administrator grants, general role editor or analysis UI.

## Approved decisions

1. **Admit new analysts only.** Show all active admissions, including people who have yet to sign in. Reject an already admitted email with a conflict. Granting ANALYST to an existing administrator would make dual roles easier to set up but would also let an administrator grant themselves data access. Keep existing dual roles intact.
2. **Protect self and the bootstrap administrator.** Allow removal of any other member, including a dual-role administrator, with explicit confirmation showing the email and roles lost. This preserves the configured recovery account. Protecting every administrator would be simpler but would leave no way to revoke another dual-role member through the app.
3. **Retire membership and bind sessions to its ID.** Keep inactive rows for future ownership and attribution. Use a Flyway migration to scope email and provider identity uniqueness to active rows, retaining the unique bootstrap slot. Readmission creates a fresh UUID with analyst access only. Hard deletion simplifies uniqueness but loses the durable reference.

F002 checks current membership by issuer, subject and email. After readmission and a fresh login those values can match again. Capture the admitted UUID in server-side authentication at login and require it to match on every protected operation alongside F002 checks. Require fresh sign-in for sessions missing the ID. This avoids enumerating Redis sessions and closes the gap even if an old browser stays idle throughout removal and readmission. Revocation takes effect on the next protected operation after commit. An idle browser may still display previously loaded content.

## Workflow and API

Keep the service inside identity. Require current administrator access for every operation. Reuse session CSRF protection for writes and existing error responses. Show a Team view only to administrators, refresh after changes and clear private state on session loss.

| Request | Expected result |
| --- | --- |
| GET /api/v1/team | 200 with active memberships ordered by email, ID, roles, first-login status and removal eligibility. Omit provider identifiers. |
| POST /api/v1/team | Accept only email. Trim and lowercase as in F002. Return 201 for a new analyst, 400 for invalid input or 409 for an active duplicate. |
| DELETE /api/v1/team/{id} | Transactionally deactivate the targeted membership. Return 204, 404 for missing or inactive IDs, or 409 for protected targets. |

## Acceptance criteria

- In separate demo browsers, sign in as admin and analyst. Only admin sees Team. Verify anonymous reads return 401, analyst reads and writes with valid CSRF return 403, and admin writes without CSRF fail. Verify service checks independently.
- Admit ` Outside@Example.Test `. See one pending analyst. Concurrent duplicate submissions produce one admission. Invalid input and attempts to supply roles leave grants unchanged.
- Sign in as `outside` and see analyst access only. Confirm the list reflects first login. The admitted `unverified` fixture still fails login.
- Remove outside. The next GET /api/v1/me from that session fails and invalidates it. Fresh login fails while removed.
- Repeat with a second idle session. Readmit the same email and sign in afresh before using the idle session. Verify the new ID differs, the idle session fails and a stale DELETE using the old ID leaves the new admission intact.
- Verify self and bootstrap protections via direct requests. Remove `both` as bootstrap admin and verify loss of both permissions. Simulate a failed write and verify the UI reports failure without claiming success.

On 2026-12-19 the developer explicitly approved all three decisions above and requested implementation.

## Implementation walkthrough

1. `Account` mounts `Team` for administrators. Opening the view loads the list. Writes send the CSRF token from `GET /api/v1/me` in `X-CSRF-TOKEN`. Example admission body is `{"email":"outside@example.test"}`. A failed write leaves the existing list intact and a session denial clears the view.
2. `TeamController` validates the request. Each transactional `TeamService` method calls `TeamAccess.requireAdministrator()`. The API projects only the member fields needed by the client. The same predicate controls button visibility and removal.
3. Flyway V3 replaces two global unique constraints with partial unique indexes. PostgreSQL arbitrates simultaneous inserts. A zero insert count produces 409. Removal locks the active row by ID and JPA writes the inactive flag at commit. First sign-in and removal therefore serialize on that row.
4. `SecurityConfig` stores the principal returned by `TeamAccess.admit` in the Spring Security session. Each service check reloads the active UUID and compares the provider binding and email. Existing pre-F003 sessions require fresh login. The extra database read buys immediate revocation without a Redis session scan. Inactive rows consume storage and still contain identity data.

**Interview question.** Why can checking a verified provider subject on every request still let an old session regain access after readmission? Explain the difference between a provider identity and a single period of team membership.

## Manual checklist

Run `docker compose up --build` at the repository root with Docker running. Open [the local demo](http://localhost:8081) in independent browser profiles. All demo passwords are `demo-only`. Use the `outside` fixture for changes. If already admitted, remove it first.

- [ ] As `admin`, open **Manage team**. Confirm your own row has no Remove button. As `both`, confirm neither your own row nor the bootstrap admin can be removed.
- [ ] Add `Outside@Example.Test`. Expect one lowercase analyst awaiting first sign-in. Submit it again and expect a duplicate warning. The `unverified` login still fails.
- [ ] Sign in as `outside` in two separate profiles. Leave one idle. Verify there is no management control and opening `/api/v1/team` directly in the other profile returns 403. Refresh the admin list and check the sign-in status.
- [ ] Cancel removal once, then confirm it. Reload the first outside profile and verify sign-in is required. A new login fails. Readmit the email and sign in afresh in the first profile. Reload the idle profile and verify it still requires sign-in.
- [ ] For a failure experiment, set the admin browser offline in developer tools and try removing outside. Check for a failure message and no false success. Restore connectivity, refresh the list and remove outside to restore the initial active team.

## Verification on 2026-12-19

- Passed `(cd backend/insightflow-app && ./mvnw spotless:apply verify)`. All 17 tests passed with no skips, including PostgreSQL and Redis integration, independent concurrent admission transactions, CSRF, membership checks, readmission, stale deletes and module boundaries. Spotless and packaging passed.
- Passed `(cd frontend && npm run verify)` using the installed dependencies. All 11 tests passed along with type checking, ESLint, Prettier and the Vite production build. Component tests cover confirmation, protected controls, CSRF headers, refresh, failed writes and session loss.
- Passed `./scripts/smoke.sh` in an isolated Compose project, including backend and Redis outage recovery.
- Two exploratory Python HTTP login attempts stopped at Keycloak with HTTP 400. Keycloak reported a missing login cookie. Neither attempt exercised the team API.
- Passed a one-off headless Chrome run against a disposable Compose stack with real Keycloak login. Used Manage team to add, remove and readmit outside. Confirmed analyst list access returned 403, the removed session returned 401 and the idle session still returned 401 after a fresh successful login. The temporary browser harness is separate from CI.
- Passed `git diff --check`. The developer accepted F003 on 2026-12-20. The checklist remains for regression testing. F003.1 will replace manual admission with self-registration.
