# Explore InsightFlow in 5–10 minutes

Use a running instance or follow the [local setup](DEVELOPMENT.md#run-the-demo). Sign in with a new analyst account. Use invented business details. Live answers consume the operator's Gemini quota and can vary.

1. **Explore the data.** Open **Returns**. Follow item_id to order_items and close the drawer. Ask “Show the latest five returns by request date and ID descending.” Expect 51090, 51089, 29170, 29169 and 80473. The settlement date is unavailable. Try requesting that date and look for clarification.
2. **Inspect a chart.** Start a new conversation and choose **Monthly trend**. Submit the editable question. Completed orders from June through November 2026 should be 766, 833, 836, 791, 1,628 and 1,361. Expand **SQL, dates and filters** to check the date bounds.
3. **Investigate a decline.** Choose **Investigate a decline** in a new conversation. Watch progress and inspect the evidence. Try **What about Karnataka?** Compare completed orders by shipping region in November 2025 and November 2026. Maharashtra volume fell from 400 to 300. Karnataka held at 300 while spend per order fell. Neither result establishes a marketing cause.
4. **Save evidence.** Reopen the conversation from history. Choose **Download PDF**, include both responses and save. Compare the values and assumptions with the selected versions. The browser creates the file locally. Anyone you give the file to can read it.
5. **Try a boundary.** Ask “Delete order 6993.” Expect no write. Recheck the order. A model failure or clarification alone doesn't demonstrate that the SQL validator rejected a statement.

### V2 reference values

Run the [independent SQL](../infra/analytics/reference.sql) using the [analytics setup](DEVELOPMENT.md#analytics-demo). The four starter questions and suggested replies are editable. Only sending a question consumes quota.

| Shipping region | November | Collected on completed orders | Settled refunds | Net revenue | Net per completed order |
| --- | --- | ---: | ---: | ---: | ---: |
| Maharashtra | 2025 | ₹663,592.05 | ₹50,330.15 | ₹613,261.90 | ₹1,533.15 |
| Maharashtra | 2026 | ₹524,240.90 | ₹42,389.10 | ₹481,851.80 | ₹1,606.17 |
| Karnataka | 2025 | ₹745,016.60 | ₹40,956.40 | ₹704,060.20 | ₹2,346.87 |
| Karnataka | 2026 | ₹566,227.85 | ₹51,391.30 | ₹514,836.55 | ₹1,716.12 |

Attribute revenue to the original order month. The snapshot includes no capture or settlement timestamps. For **Top products**, Cotton tee leads 2026 with 557 completed units. Maharashtra's leader is Polo shirt with 423. For **Customer loyalty**, 1,200 repeat customers paid ₹43,228,875.90 on completed orders before refunds.

## Architecture

```mermaid
flowchart LR
  User[React workspace] -->|HTTP and SSE| App[Spring Boot MVC]
  User -->|Sign in| Auth[Keycloak]
  App -->|OIDC| Auth
  App -->|Session| Redis
  App -->|Owners, versions, glossary| Store[(Application PostgreSQL)]
  App --> Worker[Bounded investigation workers]
  Worker -->|Spring AI| Gemini
  Worker -->|Candidate SQL| Guard[Validation and binding]
  Guard -->|Restricted JDBC| Data[(Analytics PostgreSQL)]
  User -->|Saved evidence| PDF[Local PDF]
```

The model proposes SQL. The backend checks current analyst access and ownership, discovers schema and validates each candidate and correction. A separate database role limits reads. Two workers and four waiting slots bound concurrency on one backend. Each version gets 90 seconds including queue time. Individual queries get 30 seconds and a 10,000-row result limit. These limits do not cap total visitor spending.

```mermaid
sequenceDiagram
  participant B as Browser
  participant A as Spring Boot
  participant P as Application DB
  participant W as Worker
  B->>A: Submit question with session and CSRF token
  A->>P: Save owner and version
  A-->>B: 202 with ID and version
  B->>A: Subscribe to version events
  loop Within investigation budget
    W->>W: Generate, validate, execute and inspect evidence
    W->>P: Persist progress and evidence
    A-->>B: SSE snapshot
  end
  B->>A: Read saved version after terminal event
  A->>P: Check owner and load snapshot
  A-->>B: Answer or explicit failure
```

## API walkthrough

Sign in through the browser first. An analyst can open `/api/v1/schema` on the same origin to inspect current tables, column metadata and key relationships. Guests receive 401 and signed-in accounts without analyst access receive 403. In the app tab's developer console, run the following once. It submits one real question. The browser handles the session cookie. Keep the session and CSRF token private.

```js
const me = await fetch("/api/v1/me");
if (!me.ok) throw Error("Sign in first");
const { csrfToken } = await me.json();
const response = await fetch("/api/v1/questions", {
  method: "POST",
  headers: {"Content-Type": "application/json", "X-CSRF-TOKEN": csrfToken},
  body: JSON.stringify({question: "Show the latest five order IDs by placement time and ID descending."})
});
if (response.status !== 202) throw Error("Submission returned " + response.status);
const { id, version } = await response.json();
const path = "/api/v1/questions/" + id;
const events = new EventSource(path + "/versions/" + version + "/events");
events.onmessage = async ({data}) => {
  const {state, revision} = JSON.parse(data);
  console.log(revision, state);
  if (!["QUEUED", "RUNNING", "CANCELLING"].includes(state)) {
    events.close();
    console.log(await (await fetch(path + "?version=" + version)).json());
  }
};
events.onerror = () => { events.close(); console.warn("Check saved history"); };
```

A different analyst requesting the same version should receive 404. An unauthenticated request to `/api/v1/me` returns 401. Disconnecting the stream leaves work running.

## Evidence

The F022 and F025 figures below describe the original 16-order dataset. See [F027](features/F027-portfolio-dataset-and-guided-exploration.md) for V2 verification.

- [F022 live evaluation](features/F022-ai-evaluation.md) recorded 6/10 passes with Gemini 3.5 Flash Lite. Misses included a date boundary, invalid output on a definition and a write request, and clarification on a private read. Neither denial case executed SQL.
- [F025 Quick results](../performance/RESULTS.md) measured 0.89 answers/s with four analysts on an M2 using a local model fixture. Lookup p95 was 1,055 ms across 29 samples and comparison p95 was 1,559 ms across 13 samples. The latter was the maximum. Each scenario measured only 45 seconds. An earlier eight-user warm-up hit a queue-full 503. The final run had zero rejections. Conversation reads remain sequential. Full was not verified end to end.
- [Release rehearsal](REQUIREMENTS.md#6-release-rehearsal) defines the broader reference cases. [Verification commands](DEVELOPMENT.md#verify-changes) run offline model checks and a disposable Compose smoke test. See the [F026 record](features/F026-release-and-portfolio.md) for current results.

## Operating limits

Keep the Gemini key in the backend environment only. A separate checkout needs its own operator configuration. Before public hosting, replace local credentials and the demo realm, configure HTTPS and production redirects, and decide how to limit shared quota consumption. Open registration makes repeated requests possible. The disposable portfolio setup has no verified backup procedure. Glossary deletion still physically removes entries.
