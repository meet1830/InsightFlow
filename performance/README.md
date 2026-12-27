# InsightFlow performance lab

Run from the repository root with Docker Compose v2+, JDK 25, Node 22.18+ (built-in TypeScript support), npm and Python 3.10+. Keep the machine awake. Close competing workloads for comparable measurements. No Gemini key is needed. Use only synthetic data on this machine.

```sh
npm ci --prefix performance/playwright
(cd performance/playwright && npx playwright install chromium)
performance/stack up -d --build --wait
curl -fsS http://localhost:28081/api/health
performance/benchmark
```

The current lab uses the same 25,000-order V2 seed as the app. An older lab volume requires an explicit upgrade. Stop its backend and run `performance/stack run --rm provision psql -h database -U insightflow -v rebuild=1 -f /fixtures/setup.sql` only if you can discard the lab's synthetic analytics rows. Then start the lab again. Earlier [results](RESULTS.md) used V1.

Alternatively set `export CHROME=1` for installed Chrome. The wrapper uses project `insightflow-f025`, disposable databases and a separate realm with eight load-test analysts. It ignores the project .env and overrides the model key. The performance profile sends requests to the local HTTP fixture. Never use this stack for real accounts. Treat the results directory and Gatling target as private. An interrupted login may leave temporary session cookies under results.

Use [Grafana](http://127.0.0.1:23000/d/f025/insightflow-capacity) and [Prometheus](http://127.0.0.1:29090/targets) locally. The backend has no published port. The frontend proxy does not route Actuator metrics. Grafana provisions a read-only viewer and a dashboard. Prometheus samples every two seconds. A brief queue spike may occur between scrapes. Check the wait timer and rejection counter too.

## Experiments

Run commands sequentially. The fault script intentionally stops Redis and kills the backend in this project. It verifies owner boundaries, 429, 503, malformed output, timeout, queue rejection, cancellation, recovery and manual retry. Do not run it against an active benchmark.

```sh
node performance/playwright/faults.ts
performance/benchmark
```

| Command | Scenarios | Warm-up | Measurement | Repetitions |
| --- | --- | --- | --- | --- |
| `performance/benchmark` or `performance/benchmark quick` | Lookup, 4, 8, 4 slow, large PDF | 10 s | 45 s | 1 |
| `performance/benchmark full` | Quick plus standalone comparison and browser | 60 s | 300 s | 3 |

Quick is the default showcase run. Allow about 6–8 minutes with the stack running. Full is optional and takes over two hours. The four- and eight-analyst workloads already include comparisons and browser activity. Each mode prints its private directory under `performance/results`. Each scenario has a combined `summary.txt`, a log per repetition and `run-*` directories with timing samples and a Prometheus snapshot. Inspect the log if a scenario fails. Incomplete runs stop the suite. To review one completed scenario from its saved data, run `python3 performance/report.py performance/results/quick-XXXXXX/4/run-1` with the printed directory name.

- Gatling reuses distinct demo sessions established by Playwright and requests fresh CSRF tokens. It measures acceptance separately from wall time through SSE completion and the verified detail GET. F022 C1 and I1 run the real SQL path. Independent reference calculations use the seeded orders. A comparison requires both counts and a measured finding. Successful interactions pause two seconds before the next submission.
- A browser analyst searches 1,000 seeded conversations, alternates five and fifty turns, waits for the last table and reply field, then saves the current chart answer. The large scenario downloads a separate 10,000-row answer. PDF.js checks the question and table evidence after the download. Fixture setup, sign-in and PDF validation are outside individual action times. The browser loop includes a page reload and a two-second pause. Long tasks include page initialization.
- Four analysts means two lookups, one comparison and one browser. Eight doubles every role. Only at eight analysts, a 503 is classified as overload if the owner can retrieve the corresponding saved failure with the queue-full message. Warm-up and measured rejections are counted separately and excluded from success timings. Other 503s fail verification. The slow repeat changes the HTTP fixture delay from 500 ms to three seconds per attempt. Token counts are synthetic. The overload experiment holds two workers, queues four jobs and checks a seventh without paying for external calls.
- Timings use milliseconds and nearest-rank percentiles. Read counts are requests. Rates count successful completions within measured time of actions initiated after warm-up. A final operation can finish after the window and contribute latency only. Small samples are printed for inspection. Keep the two-second scrape interval in mind for peak resource figures. Gatling's HTML report includes warm-up, protocol messages and close operations. Use the CSV summaries for user-facing latency.
- Reconcile a failure with `performance/stack logs --tail 100 backend`. For a stopped Redis or backend, use `performance/stack up -d --wait`, then sign in again. Verify manual retry creates a new version. Use `performance/stack down` when finished. This retains the isolated volumes for inspection.

## Verification

```sh
(cd backend/insightflow-app && ./mvnw -B -ntp verify)
backend/insightflow-app/mvnw -B -ntp -f performance/gatling/pom.xml test-compile
npm run check --prefix performance/playwright
```

Keep elapsed-time budgets out of shared CI. The normal backend suite exercises deterministic admission, deadlines, cancellation, isolation and model attempt metrics.

## F028 local memory trial

Use the prerequisites above with Docker cgroup v2. Stop the F025 lab first because the ports are shared. The sizing wrapper selects a separate project and volumes. Start only the listed services to exclude the monitoring stack. Builds and Chrome run outside the limits.

```sh
performance/sizing up -d --build --wait backend frontend
performance/sizing-memory
CHROME=1 node performance/playwright/sizing.ts
performance/sizing-memory
performance/sizing down
```

Expect two matching yearly count pairs, a third successful login and no OOM events. The script uses a three-second offline response delay per call and checks that another user cannot read the first user's work. Repeat the Node command to exercise warm sessions with new logins. To test recovery, run `performance/sizing restart backend`, wait for health and repeat. The memory report reads each live container separately. Peaks include file cache and can occur at different times. The max counter tracks limit pressure, even if reclaim succeeds. See [F028](../docs/features/F028-aws-deployment.md) for limitations.

## F028 HTTPS trial

Use the same prerequisites as the memory trial and Docker Compose 2.24.4+ for port replacement. Stop the other performance stacks first because they share the fixture port. From the repository root run the following with Chrome installed.

```sh
# First use only. Reuse this installation's generated credentials on subsequent runs.
python3 infra/hosted/configure.py --local
performance/hosted up -d --build --wait
performance/hosted exec -T proxy cat /data/caddy/pki/authorities/local/root.crt > secrets/trial/root.pem
curl -fsS --cacert secrets/trial/root.pem https://localhost:28443/api/health
performance/sizing-memory --hosted
CHROME=1 node performance/playwright/sizing.ts --hosted
CHROME=1 node performance/playwright/hosted.ts
performance/sizing-memory --hosted
performance/hosted down
```

Expect UP, five simultaneous investigations across two analyst sessions, five matching 12,568 and 11,585 count pairs, a successful third login, no OOM events and a registration-to-logout pass. Only the local test browser contexts ignore certificate errors. Curl independently validates the hostname and certificate against the lab root. Do not install the root system-wide. For recovery, repeat from the up command without rebuilding or replacing secrets. Retain the original root and verify it still works. Down keeps the synthetic data and TLS volumes.

For manual testing, open https://localhost:28443 in an isolated browser profile, register a synthetic address, ask “Investigate yearly order counts, compare 2026 against 2025 in Asia/Kolkata.” and sign out. Expect a local certificate warning in a browser without the test root. The local model only recognizes the two fixture question prefixes. A different question should fail without exposing provider details. See [the deployment record](../docs/features/F028-aws-deployment.md) for the hosted configuration and remaining launch gates.

### Hosted usage limits

While the isolated HTTPS trial is running, run `CHROME=1 node performance/playwright/limits.ts` alone. This resets only usage keys inside the disposable insightflow-https Redis service at start and end. It verifies a saved lookup, seeds counters at each ceiling and attempts a retry. Expect HTTP 429, unchanged version and evidence, and no new fixture calls. Five invalid signup submissions should reach Keycloak and the sixth should be denied by the proxy. The registration check varies client-supplied address headers. Do not run other scenarios concurrently.

To exercise ordinary restart persistence, run the hosted login and question test, count usage keys with `performance/hosted exec -T redis redis-cli --scan --pattern 'usage:*' | wc -l`, run `performance/hosted restart redis`, wait for health and compare the count before a counter expires.
