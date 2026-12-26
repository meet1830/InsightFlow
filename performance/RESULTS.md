# F025 Quick benchmark · 26 December 2026

Run `CHROME=1 performance/benchmark` after the [lab setup](README.md). The final run used installed Chrome on an Apple M2 with 16 GiB RAM, JDK 25, Node 22.24 and Docker Desktop with eight CPUs and 8,319,705,088 bytes available. Load drivers, monitoring and the application shared this machine. One backend had two workers, four queue slots, a 90-second investigation deadline and four analytics connections. PostgreSQL and Redis were real. The local Gemini fixture delayed each HTTP response by 500 ms or 3 s. No live API quota was used.

Each scenario ran once with a 10-second warm-up and 45-second measurement. Users paused two seconds between journeys. The lookup expected 16 distinct orders with items. The two-call comparison expected 6 and 10 orders in 2025 and 2026, with a verified finding. Each browser had 1,000 synthetic conversations plus any prior lab history. The app and databases stayed warm between scenarios.

## User-visible timing

The following times include the POST, progress stream and verified version GET. Each cell gives sample count, median and nearest-rank p95 in milliseconds. The rate combines successful lookups and comparisons completed inside the measurement window. The final in-flight journey can contribute a latency sample after that window. For fewer than 20 samples, p95 is the observed maximum and should be treated as descriptive only.

| Analysts | Lookup n / p50 / p95 | Comparison n / p50 / p95 | Answers/s |
| --- | --- | --- | --- |
| 1 | 15 / 1041 / 1051 | — | 0.31 |
| 4 | 29 / 1035 / 1055 | 13 / 1544 / 1559 | 0.89 |
| 8 | 59 / 1035 / 1047 | 26 / 1539 / 1551 | 1.82 |
| 4, slow model | 16 / 3560 / 4566 | 6 / 6581 / 6611 | 0.42 |

At four analysts the lookup POST alone took 14 ms median and 20 ms p95. The complete lookup took about a second because it included generation, validation, execution, persistence and the stream's 500 ms update cadence.

## Where the time went

Prometheus sampled every two seconds. Timer means below use changes in sums divided by changes in counts between the first and last samples. These windows differ slightly from the client CSV. Calls count HTTP attempts and synthetic token counts arrive at completion, so their boundaries can differ.

| Analysts | Mean queue wait | Mean model call | Mean SQL execution | Mean total backend job | Calls / tokens | Peak waiting jobs / SSE streams |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 1 | 0.1 ms | 508 ms | 0.55 ms | 550 ms | 15 / 300 | 0 / 1 |
| 4 | 16 ms | 524 ms | 0.58 ms | 746 ms | 53 / 1080 | 1 / 3 |
| 8 | 71 ms | 533 ms | 0.52 ms | 801 ms | 107 / 2160 | 2 / 4 |
| 4, slow model | 323 ms | 3029 ms | 0.51 ms | 4228 ms | 26 / 520 | 1 / 3 |

**The first observed constraint was worker availability during model calls.** With four users and only the model delay changed, mean generation rose from 534 to 3043 ms and comparison review from 549 to 3036 ms. Ordinary validation averaged 13 and 16 ms respectively. Saving averaged about 1 ms. Both workers were busy together in each mixed run. Neither Hikari pool showed a waiting client at a scrape. Application pool use peaked at two connections across mixed runs. Analytics activity was too brief to register on those scrapes. Peak sampled backend CPU usage was 4.32%. Test worker changes separately before changing limits. Increasing concurrency also increases provider demand.

## Browser and export checks

At four analysts, median private search time including typing and debounce was 796 ms (13 samples). The five-turn view took 6 reads and 99 ms median (6 samples). The 50-turn view took 51 reads and 313 ms median (7 samples). Consider fetching the path in one authorized request if longer conversations become common. The median longest browser task per cycle was 265 ms. This includes initialization and cannot be attributed solely to rendering or export. Vite reported a 541.49 kB chart chunk before gzip.

The median chart PDF download took 370 ms (13 samples). The separate 10,000-row download took 845 ms median (12 samples, range 836–884 ms). PDF.js verified the selected question, table evidence and chart image or final row. Browser actions made no question writes. No model calls were observed during the large export.

## Scope of the result

All five scenarios passed in 5 min 34 s on an already running stack. The final run recorded zero unexpected errors and zero rejections. An earlier Quick attempt recorded a queue-full 503 during the initial eight-user warm-up and stopped. Keep that observation when interpreting the repeat. Only the eight-user stress case now allows a rejection after verifying its persisted queue-full failure. The separate fault test demonstrated overload with two occupied workers and four waiting jobs.

Use **four concurrent analysts** as the demonstrated local target. Eight completed one short stress run, but synchronized arrivals can still exceed admission capacity. These samples cannot establish sustained production capacity, live Gemini performance or latency guarantees. Full was not required for acceptance and was not completed.
