# F025 Reliability and capacity

**M4 · R1–R6 · Done.** Depends on F023 (Done). Include the F024 workspace in the measurements. The developer agreed to the four-analyst target and combined HTTP and browser approach. The developer approved the technology stack on 2026-12-26. The developer approved the experiment design on 2026-12-26 before implementation. Fixed delays isolate application contention and measurements precede latency budgets.

## Goal

Find how much concurrent work one backend can sustain, where users first see delays or failures and whether the application recovers without losing private work. Keep existing resource limits for the baseline. Exclude multi-instance coordination, live provider benchmarking, speculative tuning and F026 backup restoration.

## Approved workload

Use a disposable Compose stack, seeded PostgreSQL, Redis, separate authenticated analyst sessions and a deterministic model stub with documented delays. Run a single-user baseline, then four active analysts, then eight. At four, two repeat short order lookups, one runs a multi-step investigation and one searches private history, opens a saved branch and exports a PDF. Double each role at eight. Keep one action outstanding per analyst and report repetitions and think time. This is an agreed small-team scenario, not measured demand.

Use an opt-in HTTP driver for submissions and progress streams, alongside real browsers for the workspace actions. Compare cold opens of 5 and 50 turns and include a chart and a 10,000-row export as separate stress cases. A browser-only driver simplifies login but can exhaust the test machine before the server. HTTP alone misses rendering and PDF generation. Keep deterministic correctness checks in CI and run timing experiments separately on a documented machine.

## Acceptance criteria

- Publish setup, hardware, resource limits, dataset and history sizes, model settings, warm-up, duration, sample counts and repeatable commands. Record completed operations per second, failures by outcome and p50/p95 by operation where samples support them. Separate HTTP acceptance, queue wait, execution and terminal result. Include stage timings, model calls and usage, active streams, queue depth, worker utilization and both database pools.
- Check answers against seeded expectations. Verify foreign search results and saved versions remain inaccessible. Measure cold-open request counts, time to usable conversation, browser stalls and time to a valid downloaded PDF. Verify selected content and no new analysis during export.
- Separately hold two workers and fill four waiting slots. Confirm the seventh submission records overload without model calls. Cancel queued and running work, verify capacity returns and complete a subsequent lookup.
- Interrupt the model, Redis and a running backend separately. Check bounded failures, no access while authorization is unverified, no automatic replay after restart, preserved history and successful recovery with explicit retry. Record recovery steps and elapsed times.
- Identify the first bottleneck using a controlled repeat varying one factor. If the mixed run shows no saturation, increase load incrementally within a documented safety limit. Distinguish client limits from server limits and report uncertainty. Recommend a supported load from the evidence.

## Evidence and decisions

F017 covers startup reconciliation and deadlines in InvestigationsTest. Extend that evidence with a real process interruption. F024 loadTimeline reads missing ancestors sequentially. F023 generates PDFs in the browser. Track the chart bundle size alongside browser timings before recommending changes.

The developer reports a free-tier Gemini limit of 15 requests per minute. Capacity and CI scenarios must use the deterministic stub with no fallback to live Gemini. Count individual provider calls, including corrections and retries, separately from analyst submissions. Results describe application capacity under the stated stub delays. They cannot establish live Gemini throughput. Keep live evaluation separate under F022.

### Approved experiment design

- Use the revised Quick default below for acceptance. Optional Full also runs each role alone with a one-minute warm-up, five-minute measurement and three repetitions per scenario. Pause two seconds between completed actions. Report sparse browser samples individually.
- Reuse suitable F022 responses behind a local Gemini-compatible HTTP stub. Inject 500 ms per model call for the baseline and 3 seconds for a slower repeat. These are controlled inputs. Exercise 429, timeout and malformed responses separately.
- Require correct outcomes, isolation, no unexpected failures or overload at four analysts, and verified recovery after injected faults. Count deliberate overload separately at stress levels. Record latency distributions before proposing numerical budgets. If four analysts exceed capacity, document the shortfall and discuss remediation.

## Approved tooling · 2026-12-26

- Run Gatling's Java DSL separately from the application. Use distinct authenticated sessions and the real CSRF and SSE contracts. Compare POST acceptance with elapsed time through the terminal event and verified version GET. Measure wall time including stream waits. Gatling supports SSE directly, while k6 would add an SSE extension.
- Use Playwright with TypeScript and Chromium for the browser role. At four analysts, run three Gatling users and one browser user. Count each actor once. Capture the time to an interactive timeline and completed PDF download, then check the file separately.
- Reuse Actuator and structured logs. Add Micrometer timers and counters for queue waits, stages, outcomes and model usage, plus gauges for workers, queue and streams. Verify both Hikari pools are distinguishable. Keep labels bounded and exclude identities and submitted content.
- Scrape the isolated benchmark stack with Prometheus on a private management interface. Provision one optional Grafana dashboard for correlating load with resource pressure. Retain benchmark summaries independently. Logs alone make cross-run comparisons harder. Defer distributed tracing and centralized logs until a diagnosis requires them.

## Implementation checkpoint · 2026-12-26

[Lab setup and commands](../../performance/README.md). The first eight-analyst run exposed a ConcurrentModificationException during Spring Session Redis save. ProgressStream now queues its first snapshot on the request thread and completes terminal snapshots without a writer thread. Added concurrent terminal reconnect coverage. Gatling isolates each SSE stream and checks the saved result.

After the fix, backend `./mvnw -o -B -ntp spotless:apply verify` passed 280 tests, frontend `npm run verify` passed 74 tests with the existing chart chunk warning. The Playwright TypeScript check passed. The rebuilt stack passed `CHROME=1 node performance/playwright/faults.ts` including model faults, ownership, saturation, cancellation, crash and Redis recovery. The explicit retry completed 12.81 s after crash initiation. Reauthenticated history took 1.624 s after Redis start returned.

The post-fix Full run was interrupted. The developer subsequently approved Quick as the default for this portfolio project and retained Full as an optional mode. Quick uses one 10-second warm-up and one 45-second measurement per scenario. Run lookup, four analysts, eight analysts, four with slow responses and large PDF. Mixed runs cover comparisons and browser activity. Report small samples explicitly.

## Verification and learning handoff

The default `CHROME=1 performance/benchmark` passed all five Quick scenarios in 5 min 34 s. See the [measured report](../../performance/RESULTS.md) for workload, latency, throughput, limitations and earlier failures. The first Quick run stopped on an eight-user warm-up 503. Only the stress case now allows a saved, verified queue-full error. The final run did not exercise that branch. The separate overload experiment verified the saved failure. TypeScript strict checking passed with `npm run check --prefix performance/playwright`. Full remains optional and unverified end to end.

Gatling submits authorized questions, waits for SSE and checks the saved version against independent SQL. Playwright signs in separate users and verifies browser downloads. Micrometer instruments admission, stages, attempts, usage and execution. Prometheus and Grafana expose trends within the isolated lab. Quick trades statistical confidence for repeatability during demonstrations.

### Manual checklist

1. Follow the [lab setup](../../performance/README.md). Confirm health is UP, the Prometheus target is healthy and Grafana opens. Run `performance/benchmark` and check all five summaries. The four-analyst run should have no failures or rejections.
2. Compare the normal and slow four-analyst panels. Look for longer model work and queue waits. Compare the measured PDF and timeline samples with the report. Exact timings will vary.
3. With no benchmark running, run `node performance/playwright/faults.ts` against the isolated project. Expect one 429 attempt, five 503 attempts, saved overload, successful cancellation, interruption without replay, explicit retry and reauthentication after Redis loss.
4. Sign in as `load1@example.test` with the demo password `demo-only` at the lab URL. Search for `load1 sample 3 turn 1`, export the current answer and check Area10000 on the last page. Stop the lab with `performance/stack down` when finished.

**Interview question.** Why can HTTP acceptance remain fast while completed answer throughput falls, and which measurements distinguish worker saturation from connection pool exhaustion?

## Acceptance · 2026-12-26

The developer explicitly accepted F025 and requested a local commit. The developer will push and verify CI. No separate manual test results were reported.

Carry the short sampling window, burst rejection at eight analysts and sequential conversation reads into the F026 release notes. Full remains unverified end to end. Use the four-analyst result only for the documented local workload.
