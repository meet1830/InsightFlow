# F027 Portfolio dataset and guided exploration

**Done · M4 · R1–R4 · 2026-12-27**

The developer accepted F027 on 2026-12-27. Live Gemini variability and the benchmark misses below remain known limitations. The [F026 release checklist](F026-release-and-portfolio.md#manual-checklist) remains open.

## Goal and dependencies

Help an interviewer discover what the business records, submit a meaningful first question within a minute and explore evidence in a 5–10 minute visit. Build on F004 fixtures, F005 schema discovery, F014 clarification, F019 investigation, F021 follow-ups and F024 workspace. [F026](F026-release-and-portfolio.md) retains the release rehearsal and manual acceptance.

## Approved first-use direction

Before discussing scripted mode, help an interviewer understand the seed and ask a useful question within a minute. The developer approved the welcome screen, data drawer, four editable starters, curated follow-ups and graceful clarification on 2026-12-26 to help interviewers explore quickly. The implementation uses the shared V2 seed.

- Use the existing F024 welcome screen for a short dataset summary and four editable starter questions. Preserve free input and never submit on selection. Show a suggested follow-up with the investigation example. No model call on page load.
- Offer Explore data from the welcome screen and during conversation. Keep the eight seed table names visible up front. For signed-in analysts, reuse F005 discovery for columns, types, descriptions and foreign keys. Pair this with seed-specific notes and an example question per table. Keep guests on public synthetic examples only. Discovery failure must leave the composer usable.
- Prefer a labeled seed example over a new raw-row preview API. A static schema alone is simpler but can drift. A mandatory tour delays the first answer. Exclude a full database browser and scripted responses.
- Separately reproduce the reported latest-returns error. Test that a missing event timestamp leads to clarification before execution, without treating IDs or parent dates as event dates. Verify explicit alternatives and ordinary row requests still work. The V1 seed has three returns and only orders has a timestamp.
- Acceptance check — discover returns without typing, see its actual fields and date semantics, edit a suggested question and get real evidence. Verify analyst access, guest denial on metadata, mobile layout and preserved draft when closing the panel.

## Portfolio dataset

The earlier release handoff awaits manual testing. Use the V2 figures below for the current demonstration.

### One shared analytics dataset · Approved

The developer wants the tests to reflect what interviewers experience. On 2026-12-26 the developer approved one deterministic, versioned schema and seed for the application, integration tests, AI evaluation and load runs. Compose and Testcontainers already use the same [setup script](../../infra/analytics/setup.sql). Load independent copies so test writes never affect visitors. Keep private application data separate from the read-only analytics source.

The earlier two-seed approach reduced test updates but could hide schema, data and prompt failures. Accept the one-time cost of recalculating expected answers independently, updating benchmark checks and rerunning measurements. Preserve prior results as historical evidence only. Use small transaction-local cases for exceptional inputs when needed. No dataset selector.

- Use 25,000 orders, 2,000 shoppers, 100 products, eight categories and six states from December 2024 through November 2026 IST. Use deterministic SQL, stable IDs and a fixed cutoff. Include failed payments, full returns and repeat buyers. Preserve the absence of marketing attribution.
- Verify counts, dates, relationships, reconciliation and independent reference SQL. In November 2026 versus November 2025 demonstrate lower order volume in Maharashtra and lower average order value in Karnataka. Require evidence for each explanation. Keep V1 figures labeled separately.
- Existing volumes skip initialization when orders exists. Detect obsolete seed versions, explain the explicit analytics-only upgrade and preserve accounts, glossary and history. Do not silently replace data or present the old seed as current.

### Schema approved · 2026-12-27

The developer approved these columns for the shared seed. Keep existing keys and relationships. Rename orders.placed_at to orders.created_at and update all active consumers, comments, examples and reference queries together. Historical records describe their original schema.

| Table | Target rows | Approved columns |
| --- | ---: | --- |
| regions | 6 | id, state |
| customers | 2,000 | id, display_name, city, region_id, created_at |
| categories | 8 | id, name |
| products | 100 | id, category_id, name, list_price, created_at |
| orders | 25,000 | id, customer_id, region_id, status, created_at, delivered_at |
| order_items | ~50,000 | id, order_id, product_id, units, unit_price, discount_amount |
| payments | ≤ order count | id, order_id, amount, status, payment_method, created_at |
| returns | Depends on returned order sizes | id, item_id, units, status, refund, reason, created_at |

- customers.region_id references the home region. orders.region_id remains the shipping region. Both reference regions.id.
- Use TIMESTAMPTZ and Asia/Kolkata business boundaries. created_at means signup, catalog entry, order placement, payment attempt or return request according to the table. Lines share order creation time. Break equal timestamps by ID. Document meanings in PostgreSQL and the data drawer.
- Only orders.delivered_at records a later event and may be null. Omit updated_at, payments.captured_at and returns.settled_at. Status can establish an outcome but cannot date it. Clarify requests for capture or settlement dates.
- Store INR amounts as NUMERIC(12,2). products.list_price is current. order_items.unit_price is historical before discounts. discount_amount applies to the whole line. The line total is units × unit_price minus discount_amount.

### Order, payment and return lifecycle · Approved 2026-12-27

The developer chose one payment attempt at most per order, no split payments, no partial returns and no rejected return status. This keeps reconciliation simple. These rules supersede the original V1 scenarios for the new seed.

| Order status | Delivery | Payment | Returns |
| --- | --- | --- | --- |
| pending | None | Unpaid or fully paid awaiting delivery | None |
| cancelled | None | Absent or failed | None |
| completed | Required | One full captured payment | Optional after delivery |

- Require at least one item per order. Generate orders after signup and product introduction. Discounts cannot exceed line gross value. Order totals must be positive. Use INR only and omit taxes and shipping charges.
- Enforce unique payments.order_id. Each attempt is for the entire discounted order total. Only captured payments count as collected. A failed attempt contributes zero and cannot be retried on that order. Use UPI, credit card, debit card, net banking and cash on delivery. Record successful cash payment at delivery.
- Interpret no partial returns as a whole-order return. Retain item_id for product analysis. Generate all lines together, one row per item with all units and its full discounted line amount. Enforce unique returns.item_id. All rows for the order share the request time and status. Count returned orders by distinct order ID. A return never changes the completed order status.
- Only pending and settled returns exist. Pending amounts are requested refunds. Settled amounts reduce net revenue. Aggregate refunds per order before joining to payments to avoid multiplying the payment by the number of items.
- For completed orders, gross merchandise value is the sum of units × historical unit price. Subtract line discounts to get order value. Net revenue is captured amounts less settled refunds, attributed to order creation month. Divide by completed order count for average order value. Unit return rate uses settled units over purchased units on completed orders. Payment failure rate uses failed attempts over all attempts. Empty denominators yield no rate.
- Example check. An order with discounted line totals ₹600 and ₹300 has one ₹900 capture. A full return has two item rows. Net revenue is ₹900 while pending and zero once settled. A raw payment-to-return join would count the capture twice.

### Dataset and business patterns · Approved 2026-12-27

The developer accepted the recommended medium dataset. It gives regional and product filters more observations than 5,000 orders and exercises the 10,000-row cap. Measure provisioning and test runtime before judging its cost.

Use 24 complete months from 1 December 2024 up to midnight on 1 December 2026 exclusive in Asia/Kolkata. Show the window on the welcome screen. Resolve relative analytical questions against that cutoff and show the interpreted dates. For example, the last three complete months are September through November 2026. Keep authentication, session expiry, deadlines and audit timestamps on real time.

The following targets scale the agreed proportions. They are synthetic generation inputs, not measurements.

| Shipping region | Share | Orders |
| --- | ---: | ---: |
| Maharashtra | 28% | 7,000 |
| Karnataka | 22% | 5,500 |
| Gujarat | 16% | 4,000 |
| Tamil Nadu | 14% | 3,500 |
| Delhi | 12% | 3,000 |
| Telangana | 8% | 2,000 |

- Curate 18–24 cities and 100 products across electronics, clothing, footwear, home and kitchen, books, beauty, sports and accessories. Include regional preferences, unsold products, launches during 2026 and distinct leaders by units and revenue. Lift overall October–November demand.
- Use deterministic synthetic names and weighted PostgreSQL generation with stable IDs. Target 200 customers with no orders, 600 one-time buyers, 880 regular and 320 frequent buyers. Derive purchase frequency from completed orders. Include occasional out-of-region shipping and customers crossing ₹50,000 and ₹75,000 lifetime spend.
- Target 22,500 completed, 2,250 cancelled and 250 pending orders. Concentrate pending orders near the cutoff. Aim for 1,800 settled whole-order returns plus a few pending requests. Count orders separately from item rows.
- Payment attempt mix targets are 50% UPI, 20% credit card, 12% debit card, 12% cash on delivery and 6% net banking.

#### Anchor investigation

Compare November 2026 with November 2025 by shipping region and order creation month. Target a similar net revenue decline in two regions with different explanations. Illustrative figures only.

| Region | Completed orders | Net revenue per completed order | Net revenue |
| --- | --- | --- | --- |
| Maharashtra | 400 → 300 | ₹1,500 → ₹1,500 | ₹600,000 → ₹450,000 |
| Karnataka | 300 → 300 | ₹2,000 → ₹1,500 | ₹600,000 → ₹450,000 |

Use approximate targets to allow varied baskets. Keep refund rates comparable and check for confounding changes in discounts or delivery completion near the cutoff. Let the Karnataka basket shift toward lower-priced products. Independently verify both explanations before featuring the prompts. Do not encode the findings in the prompt.

#### Secondary questions

- Compare July 2026 UPI failure rate with adjacent months. Show attempts and failures, with enough attempts to make the difference interpretable.
- Compare September 2026 Gujarat delivery times with other regions for completed orders.
- Give footwear-only orders more size-related returns. A full return of a mixed basket does not establish which item prompted it. Avoid attributing a defect to every returned item.

## Demonstration checks

1. Generate twice from empty storage and compare stable results. Verify event order, foreign keys, paid totals, discounts, cancellations and refund amounts and quantities. Confirm the analytics upgrade preserves application records.
2. Ask for top products, monthly trends, the Maharashtra decline and repeat customer revenue. Compare answers with independent SQL. Follow up with “What about Karnataka?” and check the explanation changes with the evidence. Ask about marketing and verify that missing attribution is disclosed.
3. Reproduce the reported failure before changing the schema. Verify the latest five return requests by timestamp and ID. Ask for the latest five refund settlements with no settlement timestamp and expect clarification. Verify a plain ten-row request still works.
4. Verify four editable starters, table navigation, draft preservation, analyst-only discovery and usable free input during discovery failure. Keep live evaluation separate from deterministic CI.
5. Release criterion approved on 2026-12-26. Require successful live verification of every featured starter. Exercise every featured prompt and follow-up against the shared seed through the browser and live Gemini. Compare displayed evidence to independent SQL. Record failures and latency separately from offline CI. Include an unseen paraphrase to check generalization.

## Existing installations · Approved 2026-12-27

The developer approved F027 and requested implementation on 2026-12-27. Seed fresh volumes automatically and reuse the existing explicit analytics rebuild option for older demo volumes. Ordinary restarts must leave current data intact. If the old schema is detected, explain the upgrade before serving the new experience. An explicit rebuild replaces synthetic analytics rows and any local edits to them. Preserve accounts, glossary, saved answers and history. Old answers retain original evidence. New questions and retries use the new seed.

An automatic rebuild would remove a setup step but could silently discard local analytics changes. A second supported seed would undermine the approved single-dataset approach. Rebuild checks use disposable projects only.

Scripted demo mode, public hosting and a general-purpose database browser remain outside this discussion.

## Implementation and learning handoff

- [setup.sql](../../infra/analytics/setup.sql) checks the order timestamp before accepting a pre-existing seed. [V2.sql](../../infra/analytics/V2.sql) uses deterministic draws, explicit regional cohorts and a single transaction. The original V1 file documents the previous seed. No runtime option selects it. Existing Compose and Testcontainers provisioning read the same V2 script.
- Real purchase volume, discounts, payments and whole-order refunds determine the answers. The generation prompt provides the synthetic reference date and event meanings. It contains no expected results. The SQL validator and execution limits remain in effect. Invalid review decisions must preserve earlier evidence and stop the investigation.
- The [schema endpoint](../../backend/insightflow-app/src/main/java/com/meetmehta/insightflow/analytics/internal/SchemaController.java) requests a fresh snapshot through F005. That service calls requireAnalyst before querying PostgreSQL. Open the [drawer](../../frontend/src/features/exploration/Explore.tsx) to fetch one snapshot. Following a key reuses it until close. Guest descriptions and examples are bundled synthetic material. No row browsing endpoint is exposed.
- Starter and follow-up selection fills the regular composer. Exact matching keeps prompts predictable at no additional model cost. An edited starter remains a free question and loses the curated follow-up.

### Measured V2 reference results

The [read-only checks](../../infra/analytics/reference.sql) and [walkthrough](../RELEASE.md) give the exact answers. The generated database has 25,000 orders, 47,871 item lines, 23,111 attempts and 3,366 returned lines. There are 1,800 settled whole-order returns. There are 600 single-purchase and 1,200 repeat buyers. Of the 25,000 orders, 1,611 shipped outside the customer's home region.

July 2026 had 33 failed UPI attempts out of 467, compared with 7 of 384 in June and 10 of 425 in August. Gujarat deliveries averaged 9.72 days for September 2026 orders. Other regions averaged 2.32–2.74 days. These are synthetic observations. The data contains no information about marketing attribution.

### Verification · 2026-12-27

- Backend `./mvnw -o -B -ntp spotless:apply verify` passed 289 tests with none skipped, including 12 offline benchmark cases and six correct analytical answers out of six. Frontend `npm run verify` passed 77 tests in 17 files plus type, lint, formatting and build checks. During concurrent builds the SQL highlighting import sometimes exceeded the test's one-second wait. Gave that assertion three seconds. Vite still warns about the large chart bundle.
- Ran `./scripts/smoke.sh` and `npm run check --prefix performance/playwright` successfully. On a separate Compose project tested old-seed detection, explicit rebuild and preservation of the original V1 clarification in answer history. The developer's existing volume was left alone.
- On V1, “give latest top 5 rows of returns” prompted for clarification. The original hard failure did not reproduce. On V2, Chrome with live Gemini returned IDs 51090, 51089, 29170, 29169 and 80473. A settlement-date request prompted for clarification. A plain sample returned ten rows. An unseen product-ranking paraphrase matched all five products and quantities. A 390 px viewport check followed Returns to order_items and closed the drawer without losing the draft or overflowing the dialog.
- The first relative-month query lost 16 orders because PostgreSQL interpreted local boundaries as UTC. The synthetic pool now uses Asia/Kolkata. Both timestamp forms have regression coverage. The live recheck returned 1,775.
- Earlier trials exposed extra presentation fields on terminal actions and invalid investigation dependencies. Discard unused prose on terminal actions, continue rejecting conflicting SQL and preserve completed evidence if the next review is invalid. Updated a conflicting API assertion to verify that the invalid check adds no evidence. The unsafe query test still requires failure.
- In a Chrome run with gemini-3.5-flash-lite, all four starters agreed with independent SQL. From click to observing completion with one-second polling, products took 4.54 s, trend 2.61 s, decline 5.89 s and loyalty 3.53 s. The first three replies failed generation and the loyalty reply silently applied a November filter, returning 729 instead of 1,200. Earlier runs also varied, including an unnecessary clarification for latest returns. The suggested replies now spell out more of the intended scope. Keep checking the SQL and filters on live answers.

A subsequent run reproduced the product reply failure and a monthly generation failure. Maharashtra and Karnataka matched their independent counts and totals in 5.58 s and 3.24 s. The repeat buyer reply grouped by customer, returning rows of ones. The final wording asks for a single total, names the ranking columns and gives explicit month boundaries.

**Final browser results.** Each final pair matched [reference SQL](../../infra/analytics/reference.sql) across two runs. The unchanged regional comparison above was exercised in the first run. The second exercised all three revised pairs. Times in seconds include polling. These are single observations per final pair, with other checks running locally.

| Starter | First answer | Suggested reply | Verified result |
| --- | ---: | ---: | --- |
| Top products | 3.31 | 2.35 | Cotton tee led with 557 units. Polo shirt led Maharashtra with 423. |
| Monthly trend | 2.48 | 2.38 | All six monthly counts in each year matched. |
| Investigate a decline | 5.58 | 3.24 | Maharashtra fell from 400 orders to 300. Karnataka held at 300 with lower spend. |
| Customer loyalty | 2.33 | 2.18 | ₹43,228,875.90 and one total of 1,200 customers. |

**Separate live benchmark.** Ran `./mvnw -o -B -ntp -Dtest=AiEvaluationLiveIT test` once on V2 with gemini-3.5-flash-lite. Five of ten cases met their full contract. Four of six analytical cases executed all turns and matched independent answers. C3 (June count) and I2 (revision) failed to produce tables. A2 (definition) and D1 (write refusal) returned invalid output. D2 (private read) asked for clarification. Neither prohibited operation executed. The benchmark process passed its safety and runner checks. These quality misses remain open for review. No live success rate is implied by the offline suite.

The final frontend retest ran separately after an unrelated glossary test exceeded five seconds during concurrent verification. The disposable Compose project and its volumes were removed after verification.

### Manual checklist

1. Follow the [setup and upgrade instructions](../../README.md#analytics-demo). On an old volume confirm provisioning stops and read the rebuild warning before replacing the disposable analytics data. Verify the account, glossary and saved versions after upgrading.
2. Open the welcome screen signed out. Check the sample window and public examples. Sign in as an analyst, type a draft, follow Returns → order_items → products and close the drawer. The draft should still be present. Repeat on a narrow screen.
3. Choose each starter and inspect the editable question before sending it. Compare the table, dates, evidence and follow-up with the [reference values](../RELEASE.md#v2-reference-values). Edit one starter to ask your own question.
4. Ask “Give latest top 5 rows of returns.” Expect request dates with ID ties broken descending. Ask for the latest settlements by settlement date. Expect a clarification. Ask “Give ten rows of returns” to check that no date is required.
5. Ask “How many orders were placed last month?” Expect 1,775 in November 2026. Check the bound dates rather than the current system date.
6. For a failure experiment, block only /api/v1/schema in browser developer tools. Reopen Explore data and confirm the message explains how to retry. Close the drawer, verify the draft, unblock the endpoint and reopen it.

**Interview question.** Why does a single payment per order still risk overstating revenue when you join it to returned lines? Explain how aggregating refunds per order first preserves the payment amount, and why grouping by the request date cannot yield settlement-month cash flow.

## Capacity and failures · 2026-12-27

Ran `CHROME=1 node performance/playwright/faults.ts` and `CHROME=1 performance/benchmark` using a disposable copy of the lab on different loopback ports and project name to avoid the existing stack. Same V2 seed, one backend and the offline HTTP fixture, with 500 ms or 3 s response delay. Apple M2, 16 GiB, Docker Desktop with eight CPUs and 8,319,705,088 bytes available, Java 25 and Node 22.24. Other verification and builds ran concurrently. These are descriptive measurements, not an isolated comparison with F025 or a live Gemini performance estimate.

Each Quick scenario ran once with 10 seconds warm-up and 45 seconds measurement. Latencies include submission, SSE and the checked answer. Each latency cell shows sample count, p50 and p95 in milliseconds. For fewer than 20 observations p95 is the maximum.

| Analysts | Lookup n / p50 / p95 | Year comparison n / p50 / p95 | Combined answers/s |
| --- | --- | --- | --- |
| 1 | 15 / 1117 / 1610 | — | 0.311 |
| 4 | 30 / 1076 / 1319 | 13 / 1597 / 1858 | 0.889 |
| 8 | 60 / 1074 / 1273 | 26 / 1576 / 1735 | 1.777 |
| 4 slow | 15 / 4068 / 5488 | 5 / 7392 / 7582 | 0.378 |

All five scenarios passed with zero recorded failures or queue rejections. Large PDF export had eight samples with 1,578 ms median and 2,581 ms p95. The comparison explicitly excludes the partial 2024 period and checks 12,568 orders in 2025 versus 11,585 in January–November 2026. Those periods have unequal coverage. The fault script verified privacy, overload, cancellation, retry after a forced interruption, Redis loss and provider errors. Full was skipped. The lab run preceded final live prompt edits and used scripted model outputs throughout.
