# F024 · Conversation improvements

**Done · 2026-12-26** · [M4 Deliver and verify](../ROADMAP.md#m4--deliver-and-verify) · R1, R4, R5, R6

The developer reassigned F024 to project improvements. The original filename is retained for existing links. Email remains outside the portfolio release.

## 1. Conversation timeline and per-question versions

**Goal.** Read an investigation from top to bottom. A follow-up adds a question and answer below the preceding exchange. Edit changes the wording and creates another saved version of that question and answer. Keep all original evidence.

**Before F024.** Workspace showed a single version with conversation-wide arrows. Reply and Edit both submitted to the versions endpoint. The visible timeline and the context supplied to the model are separate concerns.

**Dependencies.** Preserve [F013 private history](F013-private-history.md), [F017 progress and cancellation](F017-investigation-lifecycle.md), [F021 bounded context](F021-conversational-reanalysis.md) and [F023 PDF selection](F023-report-download.md).

### Approved interaction · 2026-12-25

The developer approved the timeline, per-question versions and branching. Preserving each continuation keeps evidence tied to the correct inputs without automatically rerunning later questions.

- Keep one composer below the conversation. Append each follow-up and show its progress and answer in place. Keep earlier evidence accessible.
- Give each question its own version arrows. Edit keeps Save and run and Cancel. Retry adds another answer version for the same wording. For a follow-up edit, use the preceding turn as context so short questions still make sense. Editing the first question starts fresh.
- Tie each follow-up to the exact answer it used. Editing an earlier question opens a new continuation at that point. Switching back restores the original follow-ups. Only show one path at a time. This requires tracking parent versions but prevents old answers appearing under changed assumptions.
- A simpler alternative keeps later replies visible with a warning that they use an older answer. This makes the context for the next reply and PDF selection less clear. Avoid automatically rerunning later questions because that incurs model calls and can change evidence.
- PDF All uses the visible path and Selected pins exact versions. Preserve access to existing conversations and exports.

### Acceptance examples

1. Ask “Show Maharashtra revenue for 2025”, then “Break it down by month”. Both exchanges remain visible in order after reopening.
2. Edit the second question to “By quarter instead”. Only question two shows 2/2. Switching to 1/2 restores the monthly result without a model call.
3. Edit the first question to Gujarat. No Maharashtra breakdown appears under Gujarat. Return to the original version and recover its breakdowns. Check that references and exported tables match the selected path.
4. Verify cancellation, failed retries, stale submissions and attempts by another analyst to read, revise or export a saved turn.

### Implementation notes

V11 and QuestionService.begin already store the exact parent in reply_to. A retry retains that parent. Older edits reset context, so treat records with no parent as first-question versions. Never infer missing links from wording or chronology. Group direct children of the same answer as versions of the next question. Preserve saved IDs and evidence.

Use the newest saved path on reopen and the latest continuation under a selected version when switching. Keep stale-write detection separate from the selected parent so intentional navigation to older answers remains possible. Test this with two tabs. Keep F021 model input bounded independently of the visible history.

Scope is limited to this improvement. Automatic replay is excluded.

### Implementation walkthrough

- The authenticated owner reads `GET /api/v1/questions/{id}/branches`. Each entry is the parent of the corresponding one-based version, with zero for a root. For example, `[0,1,1,0]` describes two first-question versions (1 and 4) and two follow-up versions under 1 (2 and 3). No schema migration or new model prompt is needed.
- `POST /api/v1/questions/{id}/versions` accepts `{"expectedVersion":4,"baseVersion":2,"question":"Group by week"}`. Here 4 guards against a concurrent submission and 2 selects the question being edited. Omitting the base selects the head. Submit `reply` instead of `question` to continue from 2, or omit both to retry 2. QuestionService checks ownership and active work under the existing analyst lock.
- `timeline.ts` identifies the newest descendant, follows its parents back to the root and groups siblings for the arrows. Workspace reuses immutable answers already on screen and reads missing versions through the private API. Evidence links include the version so citations remain local to each answer. The report dialog pins the visible path and rereads selected answers before generating the PDF.
- **Trade-off.** Reusing saved parents avoids rewriting history. A cold open reads the parent list and individual answers on the path. Deep conversations with large tables can take longer to load and render. Measure this in F025. PDF response labels keep their permanent saved numbers and can skip hidden versions. Legacy edits that saved no parent appear as root versions.
- **Interview question.** Why must a write carry both a selected version and an expected latest version? What would happen if both used the selected version in a second tab?

### Automated verification · 2026-12-25

- In `backend/insightflow-app`, the first offline Maven run exposed null parent unboxing and the old reset-on-edit expectation. Fixed the root case and tested both context behaviors. Final `./mvnw -o -B -ntp spotless:apply verify` passed 279 tests with zero skips, including the private branch API, stale writes and selected parents.
- In `frontend`, `npm run verify` passed type checking, lint, formatting, 60 tests and the production build. Coverage includes restoring an edited branch, access expiry, stale drafts, malformed parents and excluding hidden siblings from a PDF. Vite reported a non-blocking chart chunk size warning (541.07 kB minified).
- From the repository root, `./scripts/smoke.sh` passed the isolated Compose build, service checks, backend outage and Redis recovery. `git diff --check` passed.
- Live Gemini evaluation and interactive browser acceptance were not run. The smoke test disables the model. Manual acceptance remains pending.

### Manual checklist

1. Follow the [demo setup](../../README.md#run-the-demo) with a local Gemini key configured as described in the README for live analysis. Start with `docker compose up --build` and sign in as an analyst at `http://localhost:8081`. Live questions consume model quota. Existing saved threads can be inspected without a model call.
2. Run the Maharashtra example above. Confirm one composer, both exchanges in order and no extra version created on the first question. Edit month to quarter and switch versions. Check that the SQL, tables and citations belong to the selected answer.
3. Edit Maharashtra to Gujarat. Check that the old breakdown disappears. Switch back, select the monthly breakdown and send another follow-up. Reopen from Private history and verify this path returns. Check that navigation only makes reads.
4. Choose Download PDF on any visible answer. Test Current, Selected and Entire conversation. Confirm hidden revisions are absent. Switch paths and repeat.
5. **Failure experiment.** Open the same path in two tabs. Submit in one and send a draft from the stale tab. Expect a conflict and preserved draft. Open the latest version and check that the rejected draft created no duplicate. Cancel a running follow-up and retry it. Verify that the preceding answers stay available.
6. In a second analyst profile, open the bookmarked URL. Expect no private content or export controls.

### Manual feedback · 2026-12-25

The developer tested the conversation changes and confirmed they work. Part 1 accepted. The developer requested a separate commit before part 2.

## 2. Full-screen workspace · Done

**Goal.** Make the conversation the main focus from first visit. Use the supplied screenshots as layout references. Keep InsightFlow branding and the existing analysis, branching and export behavior.

### Proposal and observable checks

- Fill the viewport. Keep a slim header above the main pane with the current conversation or section title. Allow tables and charts to use the available width while keeping prose readable. Wide tables scroll locally.
- Pin New conversation and Shared glossary above independently scrolling recent conversations. Highlight the selected entry. Keep the account control pinned below. Offer Manage team only to administrators. Use an overlay drawer on narrow screens and a collapsible sidebar on desktop.
- Open a centered new conversation composer by default. Preserve authorized bookmarks. Signed-out visitors see a disabled composer with “Sign in or register to start chatting” and a Sign in button. No private history or glossary requests before authentication. Admin-only accounts retain team management.
- In an active chat, scroll only the conversation between header and composer. Keep the composer reachable with long answers and the mobile keyboard open. Avoid pulling readers away from earlier evidence. Show a jump to latest control when scrolled up.
- Open Shared glossary or Manage team in the same content pane. Return via a recent conversation or New conversation. Keep the sidebar accessible and preserve chat state during section changes.
- Show initials and full name at bottom left. Clicking opens a keyboard-accessible popover with name, email, account ID, roles and Sign out. Escape or an outside click closes it. Restore focus to the trigger.
- Replace the status card with a compact outlined footer pill. Use Checking, All systems operational and Server unavailable with retry. Keep the existing health poll and omit endpoint details. The indicator reflects backend health only.
- Verify desktop and mobile layouts, keyboard navigation, long lists, wide evidence, sign-out, permission boundaries, outage and recovery.

### Dependencies and choices

F002 and F003.1 supply session and roles. The client requests the Keycloak profile scope alongside openid and email. The session response exposes an optional display name. Fall back to Account for missing names. No identity binding or authorization changes. Reuse F011 glossary, F013 history, F017 progress and the tested timeline above.

The developer approved the proposal on 2026-12-25, including profile scope, a system-aware light and dark theme switch, compact response actions, Enter to send and Shift+Enter for a newline. The full-screen design prioritizes the analysis and keeps navigation and account details within reach. Exclude unrelated ChatGPT features, new health probes and chat behavior changes.

### Implementation and trade-off

Part 1 is committed as `6366925`. Shell owns navigation, section visibility and theme selection. Workspace owns the draft and selected path. Keeping chat and the opened glossary mounted preserves drafts and running investigations during navigation at the cost of retaining their DOM. Team management loads for authorized administrators. Guest mode never mounts private tools.

The backend reads the OIDC name or joins the given and family names for `displayName` in `GET /api/v1/me`. Existing sessions may require signing in again to receive new claims. The account ID and role checks remain unchanged. Only the appearance preference is saved in local storage. ECharts follows on-screen theme changes while PDF charts retain a white background.

**Interview question.** Why is a profile claim suitable for the display name while access checks still read the active membership?

### Workspace verification · 2026-12-25

- Backend `./mvnw -o -B -ntp spotless:apply verify` passed 279 tests with zero skips. IdentityTest checks role flags and display name composition.
- Frontend `npm run verify` passed type checking, ESLint, Prettier, 64 tests and the production build. Initial lint failures and a test that matched the new glossary navigation label instead of the answer heading were corrected. Vite warns about the 541.44 kB minified chart chunk.
- Root `./scripts/smoke.sh` passed isolated Docker Compose startup, backend outage, Redis failure and recovery. This ran before the final scrolling and mobile sign-in adjustments. The final client build was verified separately.
- Headless Chrome with synthetic API responses, 48 history entries and five chart answers at 1320 × 800 and 390 × 800 exposed an outer scroll offset on reopen. After limiting scrolling to the thread, the header stayed at y=0. Checked independent scroll offsets, jump to latest, light and dark appearance, chart contrast, drawer, profile and guest layout. `git diff --check` passed.
- The browser check used fixtures. Live Keycloak profile claims, Gemini responses and physical mobile keyboard behavior remain manual checks.

### Workspace manual checklist

1. From the root run `docker compose up --build`. Visit `http://localhost:8081` signed out. Check the disabled prompt, registration link and absence of private navigation.
2. Sign in as an analyst. Open the profile, verify name, email, account ID and roles, then dismiss with Escape. Check that only administrators see Manage team. Verify sign-out after completing the remaining steps.
3. Open a long saved conversation. Scroll history and chat independently. Check the header, composer and account control stay in place. Jump to latest. Verify a wide table, chart, version arrows and the report dialog in both themes. Refresh to verify theme persistence.
4. Type a draft, open Shared glossary and return via the header arrow. Confirm the draft survives. Use Shift+Enter for a newline and Enter to submit with live Gemini configured. Check cancellation and retry.
5. Collapse the desktop drawer and try a phone-width viewport. Check navigation, the keyboard, the profile popover and closing the drawer after selection.
6. Stop the backend with `docker compose stop backend`. Wait for the footer to report Server unavailable. Run `docker compose start backend` and retry after startup. Check for All systems operational.

### Acceptance · 2026-12-25

The developer accepted the full-screen redesign and requested a local commit. Both parts of F024 are complete. F025 should measure the cost of loading and rendering long conversations. The chart bundle size warning remains open.

## 3. History and readability follow-up · Done · 2026-12-26

The developer approved all recommendations, including subtle SQL highlighting, to improve readability and find earlier topics across branches. The earlier acceptance stands. This follow-up builds on F013 pagination and the F024 drawer and version tree (M4, R1 and R4).

- Load the next cursor page near the bottom of the history pane. Keep scroll position and prevent duplicate requests. Stop at the last page or on failure. Retry only on request after a failure.
- Keep search above the scrolling list. Search private question text server-side across all saved versions, including follow-ups and alternate branches. Filtering loaded rows misses older conversations. Searching only the latest question is simpler but misses earlier topics. Show one result per conversation with its newest matching question and open that saved version in context. Clearing search restores recent history. Ignore stale responses and verify isolation with two analysts. Exclude answer content, SQL and result data.
- Remove the main footer. Pin the existing health pill above the account control in the drawer. Verify retry and mobile layout. Status is hidden when the drawer closes.
- Format displayed PostgreSQL with indented clauses and intact placeholders. Offer the original SQL and fall back to it on formatting errors. Preserve execution, saved evidence, bindings and reports.
- Use white surfaces, black text and primary buttons, neutral gray separators and selection states in light mode. Check focus, errors and chart contrast. Preserve PDF styling.

### Dark mode revision · 2026-12-26

The developer approved the requested change to charcoal surfaces and neutral controls, status, charts and SQL blocks for consistency with light mode. Preserve syntax highlighting, error and warning colours, theme switching and PDF styling.

### Hybrid connectivity · Approved 2026-12-26

The developer approved one startup check, API and browser connectivity signals and visible-tab recovery with capped backoff. This eliminates routine polling while connected. An idle tab can retain its last known state until the next request or network event. Retain manual retry, drafts and separate application errors.

The shared `apiFetch` wrapper observes transport failures and non-JSON gateway responses (502, 503, 504). Application responses including authentication, validation, throttling and JSON service errors demonstrate reachability. Caller cancellation is ignored. The SSE client still refreshes via the API after a stream interruption. Static assets and the probe itself bypass the wrapper.

Recovery uses a single timer and a five-second probe deadline. Browser offline or hidden events cancel pending probes. A reachable response resets backoff. A failed access refresh hides the workspace and disables interaction. Recheck access once on recovery or manually with **Check session**. Only the same analyst gets the old draft back. Logout or a changed identity discards it.

**Interview question.** Why can a 429 response confirm connectivity while a successful health check cannot authorize replaying a failed submission?

### Follow-up walkthrough

The drawer keeps the search input mounted while each new trimmed query replaces the list and aborts its pending requests. After 300 ms, the list requests `GET /api/v1/questions?q=orders`. An intersection observer watches the bottom of that pane and adds the cursor for each subsequent page of 20. Retry repeats the failed page.

QuestionService scopes the query and cursor lookup to the active analyst. PostgreSQL uses literal substring matching and selects the newest matching version per conversation before applying the cursor. The returned `matchVersion` identifies the question to scroll to after restoring its branch. A blank query uses the existing latest-version join. This avoids a search service but scans the owner's question text. Measure this cost with large histories in F025. Search terms travel in the URL, so keep query strings out of proxy logs.

Opening the SQL details loads sql-formatter and Prism on demand. React renders tokens as text. The source statement stays available even if formatting fails. The app owns connectivity state across drawer, account and workspace changes.

### Follow-up verification

- In `backend/insightflow-app`, the sandbox blocked Maven cache locks. With cache and Docker access, `./mvnw -o -B -ntp spotless:apply verify` passed 279 tests with zero skips, including private branch matching, literal search and owner isolation.
- In `frontend`, initial lint flagged unused callback argument names. After correcting the type, `npm run verify` passed type checking, lint, formatting, 65 tests and production build. Tests cover observer pagination, failure recovery, search navigation, clearing and SQL switching. Vite warned about the 541.49 kB chart chunk. SQL loads separately.
- Reviewed the diff and ran `git diff --check`. Live model behaviour remains unverified.
- Dark mode revision, 2026-12-26. Repeated `npm run verify` successfully with all 65 tests passing and the same chart size warning. Headless Chrome used synthetic data at 1320 × 800 and 390 × 800. Checked theme switching, independent scrolling and mobile drawer layout. Computed colours confirmed charcoal surfaces, white controls, neutral status and SQL, and #d4d4d4 chart bars. Backend checks were unchanged from the previous run.

- Hybrid connectivity, 2026-12-26. Initial lint found an unused test callback argument and the draft test selected the guest composer before sign-in. After fixing both, `cd frontend && npm run verify` passed type checking, lint, formatting, 69 tests and production build. The chart size warning remains. Fake timers exercised capped backoff, visibility, offline events, stale probes and recovery. Headless Chrome with a synthetic gateway recorded one health call after 16.5 seconds idle, **Server unavailable** after a 502 on history refresh and **Connected** on the next probe with two total health calls. No live Compose outage was induced. No backend changes in this revision.

### Follow-up manual checklist

1. Run `docker compose up --build` from the repository root. Open http://localhost:8081 as an analyst. In Light, check white surfaces, dark buttons, selection, focus and chart contrast. Switch to Dark and check charcoal surfaces, white controls, gray charts, SQL highlighting and desktop and mobile drawers. Verify the pill above the account and no chat footer.
2. With more than 20 conversations, scroll to the bottom. Expect older entries once each with no jump. Block the next cursor request in browser developer tools. Unblock and choose **Retry history**. The current answer should stay visible.
3. Ask “How many orders were placed?” and reply “Break it down by month”. Edit the first question to start another branch. Search for **MONTH**. Open the match and verify the saved follow-up appears with its parent. Clear search to return to recent history. Check a second analyst cannot find the first analyst's private questions.
4. Expand **SQL, dates and filters** on a table. Compare **Show original SQL** and **Show formatted SQL**. Check placeholder order and bound values. Toggling must issue no analysis request.
5. With a signed-in session, open Network in developer tools and reload. Filter for `/api/health`. Expect one startup check and no repeated checks while connected. Type an unsent question. Stop the backend with `docker compose stop backend` and select **Refresh history**. Expect **Server unavailable** and retries after 5, 10, 20, 40 and then 60 seconds. Hide the tab to pause retries. Return and run `docker compose start backend`. Use **Retry** or await recovery. Check **Connected** and the original draft after session validation. A failed history page has its own retry.
6. Use the browser's offline mode. Expect **Offline** and no recovery probes. Return online to recheck. Confirm that failed submissions are never replayed.

**Interview question.** Why must the database choose one matching version per conversation before applying the page cursor?

### Follow-up acceptance · 2026-12-26

The developer requested a local commit for the completed follow-up. The live Compose outage remains unverified. Carry the chart bundle warning and large-history search cost into F025.

## Archived email proposal · Deferred

Owners can download and share PDFs manually. Revisit email for internal or enterprise communication under a future feature ID. The following notes are historical only.

### Original goal

Let the owner email the same report they can download, inspect status after leaving the conversation and recover from mail failure without rerunning analysis.

[F023](F023-report-download.md) supplies the browser PDF generator, pinned versions, chart choice and section filters. [F003.1](F003.1-public-registration-and-admin-promotion.md) permits unverified registration. An account address alone cannot authorize delivery. Keep sign-in and downloads available without inbox verification.

Exclude arbitrary recipients, team sharing, scheduled sends, tracking opens, a separate broker and F025 capacity testing.

### Original proposal

1. **Verify the account inbox on first use.** Show the masked address from the signed-in account. Send a short-lived, single-use code with no report content. Limit requests and guesses. Bind proof to the account and exact address, invalidate it on change and recheck before sending. Never accept a recipient field. Keycloak-managed verification is an alternative if we want to configure its mail flow and refresh identity claims.
2. **Attach the F023 PDF.** Add Email PDF beside Download in the same dialog. Submit the generated Blob with the pinned selection and a request ID. Recheck analyst access, conversation ownership and every version’s eligibility in the application service. Use a fixed subject, filename and body. Bound attachment size and offer download when too large. Keep the bytes in PostgreSQL only for a bounded retry window and clear them on success or expiry. Agree on the size limit against the chosen mail transport.
3. **Track one logical request in PostgreSQL.** Scope the request ID to the owner. Concurrent repeats return one job and changed payloads under the same key conflict. A bounded worker claims queued work and rechecks access and recipient before submission. Show queued, sending, accepted by mail server, failed or outcome unknown in private history. Poll while active. Keep report data, addresses and codes out of logs.
4. **Use Spring Mail over SMTP with Mailpit locally.** Keep deployed credentials external. Allow explicit retry of definite failures using the stored PDF. If the connection drops after submission or the process stops mid-send, show uncertainty and warn about duplicates before a manual resend. SMTP acceptance cannot prove inbox arrival. A provider API with idempotency support could simplify ambiguous retries at the cost of provider-specific integration.

## Attachment trade-off

The server can authorize the selected versions but cannot prove an uploaded PDF matches them. A modified client could send other content to its own verified inbox. Attachments also remain accessible after account revocation. An alternative is to email an authenticated link to the pinned report selection and regenerate the PDF on open through F023. This avoids arbitrary uploads and permits access revocation, but requires sign-in and may produce different formatting after renderer updates. Server-side rendering would give stronger control over attachment contents at the cost of maintaining another rendering path.

### Observable acceptance checks

- Register without verification. Download still works. Only a verification message reaches Mailpit until the correct code is entered. Expired or reused codes and a changed address cannot authorize delivery.
- Change a glossary threshold from ₹50,000 to ₹75,000. Email the original selected versions with a section disabled. Check the attachment against the submitted PDF, including the original threshold, chart and final table row. Observe no new SQL or model calls.
- Attempt submission, status lookup and retry as another analyst and as a non-owner admin. Reject foreign or ineligible versions, recipient overrides and oversized uploads before queuing. Revoke access before dispatch and confirm no report leaves.
- Submit the same request concurrently and refresh the page. Observe one job and one message. Reuse its key with changed content and expect rejection.
- Stop Mailpit before submission, observe failure, restart it and retry. Confirm one intact report and persistent status. Simulate a lost acknowledgement and verify no automatic resend. Verify expired bytes cannot be retried.
