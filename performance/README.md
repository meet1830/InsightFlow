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
