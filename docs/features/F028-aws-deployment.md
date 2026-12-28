# F028 · AWS portfolio deployment

**Awaiting manual testing** · Post-release extension to M4 · R1–R6 · 2026-12-27

Give occasional reviewers a working HTTPS link with live Gemini and synthetic data. Demonstrate reproducible AWS provisioning and recovery within an initial $100 credit budget. Builds on F025–F027. Approved 2026-12-27. The developer selected Lightsail, Terraform, Docker Compose and a free subdomain for predictable costs and deployment practice. Local sizing was the first step.

## Resume here · 2026-12-28

**Live at [InsightFlow](https://insight-flow.duckdns.org/).** The $12/month Sydney server is running. Tear down by **30 April 2027**, earlier if credits run low. The last pre-apply Free plan check reported $138.96 remaining. The earlier $118.96 reading below was superseded. Current release cf351b5. Awaiting budget email confirmation, Lightsail-specific billing data and manual acceptance.

[PR #40](https://github.com/meet1830/InsightFlow/pull/40) merged as e1ea863 on main after adding the signed Linux provider checksum. Backend, frontend, smoke and infrastructure passed. GHCR denied the first backend push. Retrying the failed job succeeded in [main CI](https://github.com/meet1830/InsightFlow/actions/runs/52212441634). Authenticated package queries matched both published digests and the backend stable tag. Host pulls subsequently succeeded.

Terraform validation and both mocks passed. Applied demo.tfplan with five additions. AWS confirmed small_3_2 running in ap-southeast-2a, static IP attached, TCP 22 limited to the operator /32, public TCP 80 and 443 and no IPv6 rules. A fresh plan found no drift. Preserve ignored state and operator key. Do not reapply the consumed plan.

DNS A matched the static IP with no AAAA. The console ED25519 fingerprint matched the scanned key. Pinned it before SSH. Removed temporary browser SSH access. Both GHCR packages were public at deployment. The operator authorized the budget email and local Gemini key. Generated fresh server credentials under /opt/insightflow/secrets/hosted with .env mode 600.

Lightsail appended the bootstrap to a /bin/sh script. Bash pipefail stopped it before Docker installation. Ran the bootstrap manually via Bash and verified Docker Compose 2.40.3. Historical cloud-init status remains error. The [runbook](../AWS.md) describes the repair marker. Updated bootstrap to POSIX sh and tested under Ubuntu sh with stubbed commands. Installer readiness passed with the marker. A first plan would have replaced the server for changed user data. Ignoring creation-only user data preserves the live database and requires explicit repairs on existing machines. Final Terraform fmt, validate, both mock tests and live no-change plan passed. Three release tests and one configuration test passed. Fresh provisioning with the revised script remains untested.

Installed e1ea863 and activated its image pair. Initial TLS handshakes failed while the certificate was being issued. The deploy retries succeeded. Verified HTTP 308 to HTTPS, trusted HTTPS health UP, UI, realm discovery, active 15-minute timer and successful first timer execution. All six containers had zero restarts and OOMKilled false at inspection.

Live Chrome smoke adapted from performance/playwright/hosted.ts with certificate verification enabled. A synthetic analyst registered, asked “Count distinct orders with at least one item across all statuses.” and received a completed SSE stream and 25,000. Reopened history, downloaded a PDF with a valid PDF header, verified anonymous question access and post-logout session returned 401, and verified private routes returned 404. The synthetic account and question remain. This is one live check.

### Live verification and recovery · 2026-12-28

[PR #41](https://github.com/meet1830/InsightFlow/pull/41) merged bootstrap repairs and operator recovery scripts as cf351b5. The [backup procedure](../AWS.md#encrypted-operator-backups) streamed three PostgreSQL cluster dumps and three configuration archives over pinned SSH to the operator Mac. All three age-encrypted snapshots passed restore into fresh, network-isolated PostgreSQL 17 containers with memory-backed data. Checked memberships, Keycloak users, 25,000 orders and archive entries. A disposable wrong identity failed as expected. This verifies logical restore, not a fresh AWS host rebuild. The key and backups are on the same Mac. Escrow the key separately. No scheduled backup or cross-database atomic snapshot.

Two new synthetic analysts submitted five live Gemini investigations concurrently using the same annual comparison as performance/playwright/sizing.ts. Observed five RUNNING states. Four returned 12,568 and 11,585 orders with measured findings. Observed completion at 4,114, 5,346, 9,035 and 9,038 ms from the common submission start, including network and polling. One failed at 4,113 ms. Logs included one UNSUPPORTED_OPERATION validator rejection during this window. Do not weaken validation to improve the success rate. A peer GET, SSE request and reply each returned 404. The owner’s follow-up asking for the all-year total completed in 4,261 ms and returned 25,000. A second registration run timed out with five attempts in Redis for the shared IP. No second burst ran. Test accounts and history remain. A second independent network was not tested.

After the burst, lifetime cgroup peaks were 487.7 MiB backend, 576 MiB Keycloak and 196.4 MiB database. No OOM events in those groups. These are individual peaks. The second registration window had a minimum MemAvailable of 435,476 KiB sampled once per second over 60 seconds. Neither measurement establishes sustained capacity.

Verified another encrypted backup before reboot. No queued, running or cancelling investigations. Lightsail reboot succeeded. The boot ID changed. Within 69 seconds of the reboot request returning, public health was UP, all six containers were running and the timer was active. Both history snapshots counted nine completed and one failed. Keycloak discovery succeeded, Redis retained five registration attempts, and cloud-init subsequently reported done.

The AWS budget showed $0.893 actual account-wide spend excluding credits. Cost Explorer returned no Lightsail line for 27–28 December. This is not evidence of zero cost. The instance cost estimate API declined the standard instance. A temporary 1% actual-cost threshold ($0.15) entered ALARM. The 80% and 100% rules remained OK. Terraform plan -destroy previewed exactly five deletions with no additions or changes. No destroy plan was saved or applied. The reminder for 23 April 2027 at 08:00 IST was confirmed enabled. Follow [teardown](../AWS.md#5-teardown) by 30 April or earlier if credits run low.

[Main CI](https://github.com/meet1830/InsightFlow/actions/runs/52218246485) passed all five jobs. Reinstalled the reviewed configuration after reboot. Cloud-init now reported done. Paused the timer, checked for active work before each switch, deployed cf351b5, rolled back to e1ea863 with an exact match against both original image references, then deployed stable cf351b5. Each activation passed health, UI and discovery. Timer active afterward, original history counts retained, public health UP, disk usage 9%. Latest verified snapshot on the operator Mac is ~/InsightFlow-backups/20261228T034647Z.

### Manual checklist

- Sign in at the public URL with an existing analyst. Confirm pre-reboot history, follow-up, PDF and sign-out. The developer reported the original site worked before the recovery drill.
- Confirm receipt of the temporary $0.15 AWS Budgets alert. Remove only the 1% notification after confirmation. Retain 80% and 100%. Check the Lightsail service line when billing data arrives.
- Review the one failed live investigation, synthetic accounts and shared-IP registration limit. Accept explicitly or request changes. Keep the verified backup key safe outside the Mac.
- Interview question — Why can an image rollback pass health checks without restoring data changed by a migration?

### Pre-apply checks · 2026-12-28

Read-only preflight passed again with the account ID from the configured insightflow login. The active Free plan had $118.96 left and expires 25 May 2027 at 15:15 IST. The Sydney bundle and Ubuntu checks passed. The developer authorized pushing F028 to main, publishing to GHCR and provisioning the $12/month Sydney server with the insightflow AccountFullAccessRole once release, plan and budget checks pass. Tear down by **30 April 2027**, earlier if credits run low. Send budget alerts to the AWS account email.

STS confirmed the role. Created the InsightFlow-account-monthly account-wide budget excluding credits. AWS confirmed the supplied email is subscribed above 80% and 100% of $15 monthly actual costs. Delivery remains untested. Alerts do not stop spending. The saved local plan uses the operator RSA public key and AWS-reported public IPv4. Five additions, no changes or deletions. Verified SSH /32 and public TCP 80 and 443.

Terraform validation and both mock tests passed outside the sandbox after the sandboxed provider handshake failed. Five Python tests and the branch diff check passed. Enabled PUBLISH_INSIGHTFLOW. Main protection required [PR #40](https://github.com/meet1830/InsightFlow/pull/40). Linux validation failed with only the macOS unpacked provider checksum. Refresh both with `terraform -chdir=infra/terraform providers lock -platform=linux_amd64 -platform=darwin_arm64` and keep readonly initialization in CI.

Verify both GHCR packages before applying. The developer requested a pause after provisioning for DNS setup.

### Previous checkpoint · 2026-12-27

**Paused before billable provisioning.** The developer approved the design, local tests, revised limits and automation. The last open question was whether to create the $12/month Lightsail server. No authorization to apply the plan has been given. No AWS resources were created, images published or public URL issued. F028 remains in development.

| Area | Latest verified state |
| --- | --- |
| Workspace | Resume on `feature/F028-aws-deployment`, based on updated `main` at `7a0a08f`. The developer requested separate local commits for the completed steps. No push or manual acceptance yet. |
| Account | Use AWS CLI profile `insightflow` in the same account as the separate `banking-app` identity. Leave the default profile unchanged. The last session used `AccountFullAccessRole`. Confirm the intended role and permissions before apply. |
| Budget | AWS reported an active Free plan with **$118.96** remaining, expiring **25 May 2027 at 15:15 IST** (09:45 UTC). Roughly five months of base hosting at $12/month would cost about $60, excluding other usage. Recheck before launch and schedule teardown before the earlier of expiry and credit exhaustion. |
| Region | Sydney `ap-southeast-2a` replaces Mumbai after an organization policy denied Mumbai catalog access. Verified Ubuntu 24.04 and `small_3_2` with two vCPUs, 2 GB RAM, 60 GB disk and public IPv4. |
| Local results | Production Keycloak, isolated databases, HTTPS, registration, logout, SSE and Redis quota checks passed with an offline model. Five concurrent investigations passed under container caps. Keycloak reached 576 MiB without OOM. Host capacity and live Gemini remain unverified. |
| Current hosted limits | 50 questions per analyst and 250 overall daily, 3,000 Gemini attempts daily including retries, five registration attempts per IP per rolling hour, five workers and four waiting slots. Earlier numbers below describe prior trials. |
| Infrastructure | Terraform validation, mock tests and release simulations passed. The live preview showed **5 additions, 0 changes, 0 removals**. It used a disposable key and example IP. There is no saved plan to apply. |

### Next session checklist

1. Follow the [AWS runbook](../AWS.md). Review the working tree and the authorization above. Terraform 1.13.5 was available at `/private/tmp/if-tools/terraform` during verification. Temporary files may no longer exist.
2. Refresh the `insightflow` login if expired. Prepare a dedicated operator SSH key and current public IPv4 /32. Populate ignored Terraform inputs with the public key only. Rerun preflight and review a fresh plan, budget alerts and shutdown date.
3. Coordinate the release before starting the server. CI publication requires the changes on main and `PUBLISH_INSIGHTFLOW=true`. Push only on developer request. Verify GHCR image availability and registry access. No live GitHub Actions or GHCR run has been verified.
4. Once authorized, apply the reviewed plan, verify the firewall and host key, point a free DuckDNS hostname to the static IP, install the configuration, generate fresh server secrets and deploy. Keep credentials out of chat and Git.
5. Complete the [acceptance checks](#proposed-acceptance), including public TLS, live Gemini, monitoring, backup restoration, rollback and teardown rehearsal. Record evidence and the manual checklist here before requesting acceptance.

## Developer constraints · 2026-12-27

AWS Free plan only. Host for the remaining free period, at most six months from account creation. Any domain is acceptable. Plan teardown before the earlier of credit exhaustion and plan expiry. Verify the actual date and balance in Billing before launch. No paid extension.

## Deployment design

Provision one Sydney Lightsail Linux server with Terraform. Run prebuilt images via Compose. Keep PostgreSQL and Redis private, use production Keycloak with its own PostgreSQL database and role, replace all local credentials, and configure HTTPS, cookies, redirects and streaming through the proxy. Preserve open registration and private histories. Limit signup bursts and enforce per-user and global model quotas including retries.

Test 2 GB first under a memory limit with two concurrent investigations and a fresh login. Revisit sizing if it fails. F025 measured a different environment. Compare [IPv4 bundles](https://aws.amazon.com/lightsail/pricing/) at $12 and $24 monthly before backups and extras. Check account plan, remaining credits and expiry before provisioning. Gemini usage is separate.

Lightsail simplifies billing. EC2 offers more practice with networking and instance roles at the cost of separate storage and address budgeting. A single host accepts downtime during maintenance. Exclude high availability, Kubernetes, managed database tiers and scripted answers.

## Proposed acceptance

- Provision from scratch, deploy a versioned build, verify public HTTPS registration, login, streamed starter, follow-up, private PDF and logout. Deny cross-user access and public access to internal ports and admin tools.
- Record peak memory, failures and response times under the proposed load. Exhaust the model allowance and verify no further calls and continued access to history.
- Recover after reboot, restore an off-host backup on a fresh host, roll back a release and document teardown with retained data and residual costs identified.
- Verify alerts and record actual AWS costs separately from estimates.

Use the 2 GB IPv4 bundle, attached static IP and a free DuckDNS hostname with automatic HTTPS. If sizing fails, review options before provisioning. Confirm hostname availability at setup.

Before closure, export and verify encrypted backups outside the account, remove public DNS before releasing the address, destroy provisioned resources, check for residual charges and revoke deployment credentials.

## Local sizing · 2026-12-27

Follow the [trial instructions](../../performance/README.md#f028-local-memory-trial). The sizing wrapper reuses the F025 synthetic realm and offline Gemini protocol in an isolated F028 Compose project. It keeps the ordinary development stack untouched. Docker Desktop reported 8,319,705,088 bytes and cgroup v2. Per-container memory and memory-plus-swap limits are identical. Their sum is 1,664 MiB including the 64 MiB one-shot provisioner. This reserves a nominal 384 MiB on a 2 GiB server. The two JVMs each see two processors. There is no shared CPU or VM cap.

The first attempt hit HTTP 403. Fetch the current CSRF token immediately before submitting. The next attempt incorrectly expected all 25,000 orders. The 2025 cutoff excludes 847, so compare each year with an independent PostgreSQL grouping. Keycloak reached its initial 512 MiB limit. Reallocated 64 MiB from PostgreSQL to Keycloak and selected Serial GC for the backend only. Keycloak failed startup with a conflicting collector flag, removed before retesting.

### Repeated run with existing synthetic volumes

Passed three consecutive Chrome trials after recreating the JVMs and PostgreSQL. Each pair used separate analysts and four offline model calls delayed three seconds each. Each investigation returned 12,568 orders for 2025 and 11,585 for 2026 with a measured finding. The peer read returned 404. Timings include submission and polling at 250 ms intervals. Login time includes opening a fresh browser context and verifying analyst access.

| Trial | Pair completion from common start (ms) | Third login (ms) |
| --- | --- | --- |
| 1 | 6761, 6762 | 550 |
| 2 | 6207, 6207 | 571 |
| 3 | 6398, 6398 | 458 |

| Service | Limit MiB | Before trials MiB | Lifetime peak MiB | Anonymous memory after trials MiB |
| --- | ---: | ---: | ---: | ---: |
| Spring Boot | 576 | 426.4 | 495.9 | 491.0 |
| Keycloak | 576 | 568.1 | 576.0 | 471.7 |
| PostgreSQL | 256 | 49.3 | 60.9 | 31.5 |
| Nginx | 64 | 15.4 | 16.7 | 12.8 |
| Redis | 64 | 17.8 | 23.3 | 13.1 |
| Offline fixture | 64 | 29.1 | 31.5 | 18.9 |

Zero OOM events or kills across the six running containers. Keycloak recorded 295 limit-pressure events. File cache contributes to the totals. Peaks are separate lifetime readings and some containers survived earlier trials. Do not add them to claim a simultaneous peak.

This is a short sizing check. Retest with production Keycloak on PostgreSQL, TLS proxy, actual host overhead and sustained use before claiming host capacity. No live Gemini, signup, large exports, SSE timing or AWS resources in this trial. The tighter limits protect other services but can force cache reclaim or kill one process even when another has unused memory.

Interview question — Why can Keycloak reach its cgroup limit with a 224 MiB heap, and how would you distinguish reclaimable cache from JVM memory growth?

### Clean startup

Passed `performance/sizing up -d --build --wait backend frontend` with fresh volumes, including V2 provisioning and realm import. Both investigations completed in 7,061 ms with the same counts and access checks. Third login took 562 ms. The final `performance/sizing-memory` reported peaks of 489.7 MiB backend, 576 Keycloak, 179.1 PostgreSQL, 16 Nginx, 21.4 Redis and 19.8 fixture. Keycloak recorded 406 max events. No running service recorded OOM or kills. Passed `npm run check --prefix performance/playwright` and `git diff --check`. Only lab tooling and documentation changed.

## Hosted configuration and HTTPS trial · 2026-12-27

The developer requested local production configuration and retesting before AWS deployment. [Hosted Compose](../../compose.hosted.yaml) uses production Keycloak with PostgreSQL, private Redis, application migrations without demo memberships and the V2 synthetic dataset. Caddy terminates TLS, proxies application requests and SSE directly to Spring Boot, and serves the web UI through Nginx. The browser uses a single HTTPS origin. Token and key retrieval use the private Compose network. Only Caddy publishes ports in the hosted file. Keycloak runs with a local cache for this single-instance design. See [Keycloak proxy guidance](https://www.keycloak.org/server/reverseproxy) and [Caddy HTTPS](https://caddyserver.com/docs/automatic-https).

For a future fresh host, run `python3 infra/hosted/configure.py https://your-host.example operator@example.test` with the actual DNS name and lowercase operator email. Keep the generated secrets/hosted directory private and backed up. Populate GEMINI_API_KEY in its .env before validating with `docker compose --env-file secrets/hosted/.env -f compose.hosted.yaml config --quiet` in a clean shell. Never publish resolved Compose output. Credentials are injected as environment variables and visible to Docker administrators. The generated administrator is the application bootstrap user. Keycloak imports the realm once. PostgreSQL initializes roles and seeds once on an empty volume. Replacing generated files cannot rotate persisted credentials. Do not reuse development volumes or trial secrets.

The [local overlay](../../compose.trial.yaml) binds only loopback HTTPS and fixture control ports. It uses a separate realm with three synthetic analysts, Caddy local PKI and the performance model profile. See the [reproduction steps](../../performance/README.md#f028-https-trial). The 64 MiB proxy replaces the earlier one-shot provisioner in the 1,664 MiB cap. PostgreSQL now provisions during initialization. The seven containers ran on the same Docker Desktop environment with the ordinary development stack still running.

| HTTPS trial | Pair completion (ms) | Concurrent login (ms) |
| --- | --- | --- |
| Fresh volumes | 6756, 6757 | 480 |
| Warm | 6288, 6288 | 634 |
| Warm | 6420, 6420 | 440 |
| Recreated containers with saved volumes | 6951, 6950 | 558 |

All eight comparisons matched the independent PostgreSQL results and included findings. Each used two three-second offline responses. Peer reads returned 404. Session cookies carried Secure and HttpOnly. Registration, analyst admission, SSE terminal event, 25,000-order lookup, sign-out, 401 after sign-out and return to Keycloak login passed twice. The two registrations persisted as distinct memberships. Bootstrap login passed. Curl verified HTTPS health against the original CA before and after recreation. Admin, master realm and actuator routes returned 404. Database privilege checks confirmed each runtime role could connect only to its intended database among the three tested.

| Service | Limit MiB | Peak before recreation MiB | Peak after recreation through browser checks MiB |
| --- | ---: | ---: | ---: |
| Spring Boot | 576 | 499.8 | 491.3 |
| Keycloak | 576 | 576.0 | 576.0 |
| PostgreSQL | 256 | 208.1 | 72.5 |
| Redis | 64 | 22.2 | 21.9 |
| Nginx | 64 | 15.9 | 13.8 |
| Caddy | 64 | 36.9 | 28.9 |
| Offline fixture | 64 | 19.1 | 17.3 |

No OOM events or kills in either snapshot. Keycloak recorded 357 and 165 max events respectively. Its anonymous memory was 484.0 and 432.2 MiB. Keep the 2 GB candidate provisional. The readings include cache. This short test excludes host overhead, real CPU contention on Lightsail, public DNS and ACME issuance, live Gemini, extended load and backup restore. Recreation tested a retained volume, not disaster recovery.

Passed `python3 infra/hosted/test_configure.py`, `npm run check --prefix performance/playwright` and `git diff --check`. No application source changes. Usage controls and image delivery automation were implemented in the following stages.

## Public usage controls · approved 2026-12-27

The developer initially approved ten questions per analyst per day, fifty across the installation per day, five registration attempts per IP per hour, two existing workers and a shared Gemini cap based on the reported 3,000 RPD. Apply only to hosted deployments. Count new submissions, versions and replies after access and version checks, and count each outbound model attempt including retries. Keep history available. Use Redis atomic admission with expiration, fail closed and preserve counters across restarts. Test contention, denied requests, retries, registration and reset behavior offline.

### Implementation and checks

- Hosted Compose enables limits and Redis append-only persistence on a named volume. The ordinary development and benchmark stacks stay unlimited. Redis now also persists expiring hosted sessions. Protect the volume as sensitive. A graceful restart preserved all six usage keys. A disk loss or abrupt crash can still lose counters.
- UsageLimits checks all ceilings and increments both question counters in one Redis script after ownership, validation and version checks. Denial rolls back the pending SQL changes with HTTP 429. Redis and PostgreSQL do not share a transaction. A failed commit, cancellation or later queue failure can still spend a slot. Reads do not spend quota.
- The Gemini network interceptor reserves an attempt before transmission, including each 5xx retry. Cap with USAGE_MODEL_LIMIT (default 3000). The [Gemini daily quota](https://ai.google.dev/gemini-api/docs/rate-limits) resets at midnight Pacific time. Align question resets with it. Other clients using this Google project are invisible to local counters. Provider token and minute ceilings still apply.
- Caddy uses [forward_auth](https://caddyserver.com/docs/caddyfile/directives/forward_auth) on Keycloak registration POSTs. RegistrationGate counts attempts in a rolling Redis sorted set keyed by a hash of the connection IP. Clients behind one NAT share a limit. Recheck address visibility on Lightsail before public launch. The browser can read history after a denial. Redis outages block new usage.
- [Lab failure experiment](../../performance/README.md#hosted-usage-limits) passed for all three quota ceilings, denied retries with unchanged history and no extra fixture calls, and the sixth registration attempt with varying forwarded headers. The first browser logout check missed the temporary redirect. Waiting for navigation commit before React clears the query fixed the check. HTTPS registration, SSE, logout and private routes passed. A further constrained pair completed in 6,226 ms each with a 666 ms concurrent login and zero OOM events. These are offline fixture timings.
- Interview question — Why does checking two counters and incrementing them in separate commands allow a burst to exceed the limit? Which failure between Redis and PostgreSQL can still spend an unused slot?

Verification passed with `cd backend/insightflow-app && ./mvnw -o -B -ntp spotless:apply clean verify` (293 tests, zero failures, errors or skips), `npm run verify --prefix frontend` (78 tests and production build, chunk size warning), `npm run check --prefix performance/playwright` and `git diff --check`. No live provider or cloud tests. Stopped the isolated HTTPS lab after verification.

### Hosted capacity revision · 2026-12-27

The developer requested headroom for occasional bursts. Raise daily questions to 50 per analyst and 250 overall and run five investigations concurrently. Preserve the four waiting slots, five registrations per hour per IP and independent 3,000 attempt ceiling.

Hosted Compose overrides investigation.workers to five. Development stays at two. The analytics pool still permits four simultaneous database connections. The hosted sizing script observed five RUNNING investigations across two signed-in analysts. All five matched the reference counts in 7,111 ms with two simulated three-second calls each. A third login took 580 ms. Spring Boot peaked at 506.5 MiB and Keycloak reached 576 MiB, with zero OOM events in the capped containers. This short trial does not establish sustained capacity.

Passed targeted Maven verification (`./mvnw -o -B -ntp -Dtest=UsageLimitsTest,InvestigationsTest,QuestionApiTest verify`, 66 tests), frontend `npm run verify` (78 tests, chunk warning), Playwright type checking and `git diff --check`. The first HTTPS limits process stalled and was stopped. A separate `CHROME=1 node performance/playwright/limits.ts` run passed the updated ceilings and history checks. Stopped the isolated trial.

## Infrastructure and deployment automation · 2026-12-27

Developer requested Terraform and release automation. See the [operator runbook](../AWS.md). One Terraform root in Sydney with local operator state, imported public SSH key, a single /32 SSH rule, IPv4 web ports and one attached static address. The operator controls plan and apply. CI publishes prebuilt images after verification on main when enabled. A server timer pulls matching image digests, checks the installed configuration hash, tests public endpoints and attempts to restore the prior pair on failure. This keeps AWS credentials and SSH access out of CI at the cost of a polling delay and one-time host setup. Image rollback does not reverse schema changes.

Verified Terraform 1.13.5 with locked AWS provider 6.75.0. Formatting and validation passed. A plan-only test could not evaluate computed firewall fields, so the test applies to a mocked provider. Both mock tests passed. The account/catalog fixture, credential generator and three release tests passed. The latter render Compose and simulate publishing, an outdated workflow, unchanged releases, failed health checks, recovery and manual rollback. Shell syntax, workflow YAML parsing and git diff checks passed. No application changes in this phase.

At initial setup the only configured AWS profile belonged to another project. Read-only GetBundles, GetBlueprints and GetAccountPlanState returned AccessDenied. The subsequent Sydney preflight resolved the catalog and balance checks and enabled an unsaved preview.

Interview question — Why pin both image digests, and which deployment failures still need data recovery even if the old images start successfully?

### Account confirmation

The developer confirmed the credit-bearing account is the same AWS account as banking-app. Keep that identity unchanged. Added a read-only preflight policy and optional account ID check so the separate profile can verify plan and catalog before creating SSH or Terraform inputs. No account permissions were changed.

### Sydney preflight · 2026-12-27

The insightflow CLI profile matched the intended account and used an assumed role. An organization service control policy explicitly denied the Mumbai catalog read. Adopt Sydney (ap-southeast-2) to match the configured profile and permitted catalog. The live Free plan and credit check passed. Confirmed small_3_2 with one public IPv4, 2 GB RAM, two vCPUs and 60 GB disk at $12/month. Ubuntu 24.04 and zone ap-southeast-2a were available. Updated the policy template only. No IAM changes.

Python preflight unit tests, formatting, Terraform validation and both mock tests passed. The unsaved AWS-backed Terraform preview reported five additions, zero changes and zero removals using an ephemeral key and documentation-only IPv4. Regenerate with the operator's own inputs. Creation permissions remain unverified. No apply or publication.
