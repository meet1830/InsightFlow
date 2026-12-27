# F016 Charts and evidence

**Done · 2026-12-24 · M2 Explain and remember · R3, R4**

Depends on [F013 Private history](F013-private-history.md) and [F015 Analytical correctness](F015-analytical-correctness.md), both accepted and merged.

## Goal

Help an analyst compare values and check each plotted point against the original answer. Keep the full table, SQL, typed bindings, definitions, assumptions, alternatives and limitations accessible even if chart rendering fails.

## Approved design · 2026-12-24

The developer approved deterministic backend selection of single-series bar and line charts from executed results. Always keep the current results table visible. Offer a switch when both types apply. Use Apache ECharts in React, with responsive rendering and exact values on hover. Save the selection metadata with F013 snapshots. Preserve original rows and SQL evidence. Use only established units and dates. Skip ambiguous or unsafe charts.

This keeps selection testable and avoids additional provider usage. The initial alternative was model-suggested axes and units validated against SQL output. Revisit that only if manual testing exposes a need and the developer approves. Browser-only inference would duplicate logic for later reports. Defer multi-series, custom chart editing and exports.

## Observable acceptance and verification plan

- Use deterministic generation fixtures in QuestionApiTest and corresponding Workspace tests. For annual Maharashtra net revenue, compare every bar with the table and independent totals. Check INR and exact local start and exclusive end against SQL and bindings. Verify a missing year produces no invented zero.
- For top five products, verify names, units, stable ties and row order. Change the measure to distinct orders and check the returned alias and definition for the new meaning. Exercise an unfamiliar projection without adding a question-specific component.
- Latest five detail rows, scalar AOV, multiple unresolved measures, duplicate categories, null measures and oversized results stay table-only. Empty results show no rows. A real zero remains visible. Truncation always suppresses the chart and keeps the warning visible.
- Inject a nonexistent column, HTML-like label and unsafe numeric value such as 9007199254740993.01. Verify safe text or table fallback and exact evidence. Simulate a renderer failure and inspect SQL afterward.
- Reopen the prior version after changing the glossary and retrying. Verify original units, periods and rows without another query or model call. Check legacy snapshots, another analyst's direct API request and a revoked session. Exercise the chart and table on narrow and wide screens.

## Implementation and trade-offs

1. After bounded execution, `QuestionService` gives `ChartAnalyzer` the original column metadata, exact string rows and truncation flag. It accepts one unique text or temporal dimension and one numeric measure. A named ranking may also carry an identifier such as `product_id`. Labels ending in a separate id, uuid, code or key token are excluded. Names are heuristics. A misleading alias can still hide a measure or expose an identifier.
2. Show bars for 2–30 distinct categories. Allow a line for 2–366 ordered observations with a regular interval up to one day, weekly, monthly, quarterly or annual. Recognize PostgreSQL dates and timestamps, ISO day or month strings and four-digit years under a year label. Reverse descending lines for chronological display. Keep SQL order for bars and the table. An irregular short series gets bars. Never sample or fill gaps. Uniform spacing cannot reveal every missing period.
3. The optional `chart` field stores zero-based dimension and measure positions, ordered types (default first) and reverseLine in the existing owner-only answer JSON. No migration, duplicate rows, new endpoint or provider call. Old answers remain table-only. Switching is local. Reopening restores the default.
4. React loads the ECharts SVG renderer on demand. It observes container size and disposes the plot on switches and navigation. Tooltips use text nodes and original strings. Bars include zero. Reject non-finite values, numbers outside the safe integer range and decimals that cannot round-trip through a double. Rendering errors leave the table and evidence available.
5. Use the returned aliases for axis meaning, including explicit units such as sales_inr. Show typed SQL date values without interpreting every pair as a reporting window. Check SQL operators, assumptions and definitions for boundaries and units. A generic label like “measure” stays generic. No inference of currency, timezone or percent scaling.

**Interview question.** Why store column positions and chart choices with the answer when the application could run the latest classifier on every history read? Consider changing rules, reproducibility and the cost of storing rows twice.

## Manual checklist

From the repository root, follow the [demo setup](../DEVELOPMENT.md#run-the-demo). Configure GEMINI_API_KEY locally in the ignored .env, run `docker compose up --build`, open http://localhost:8081 and sign in as an analyst. Use synthetic questions only. Generating SQL consumes provider quota. Switching charts and reopening answers should consume none.

1. Ask “Show completed order counts by calendar year in Asia/Kolkata for 2025 and 2026. Return just year and order_count in ascending year order.” Expect a line and a Bar switch. Compare both points with the visible table. Inspect dates and bindings. Switch views and check that rows stay in order without another question request.
2. Ask “Show the top five products by units sold across completed orders. Return product_id, product_name and total_units, breaking ties by product_id.” Expect bars in SQL order and the table beneath. Hover for exact values. Resize the window and check labels, then refresh and reopen as the owner. Another analyst must have no access through the copied link.
3. Try “Latest five order IDs and placement timestamps, newest first” and “Count all orders”. Expect tables alone. Ask for orders in 2099 with no aggregate and verify no matching rows, with no invented zero.
4. For a failure experiment, block the renderChart JavaScript chunk in browser developer tools with caching disabled and reload an eligible saved answer. Expect the original rows, assumptions and expandable SQL to remain usable. Unblock and refresh to restore the chart.
5. If an expected chart is missing, note the returned column names, types, ordering and row count. Discuss any need for model assistance after testing.

## Verification · 2026-12-24

- Backend in backend/insightflow-app, `./mvnw -o -B -ntp spotless:apply verify` passed 220 tests, zero skips, including real PostgreSQL and Redis integration tests. Verified annual line selection, gapped monthly bars, historical ranking positions, access regression suite and truncation.
- Frontend in frontend, `npm run verify` passed type checks, ESLint, Prettier, 36 tests and production build. Covered switches, exact tooltip text, cleanup, missing and invalid metadata, truncation and renderer failure. Fixed an initial lint failure by aliasing the ECharts registration function. Vite warns about the lazy renderer chunk at 526.84 kB minified, 180.67 kB gzip.
- Temporary headless Chrome smoke test against the production build with synthetic API responses passed at 1280 and 500 CSS pixels. Verified SVG rendering, line-to-bar switching, retained table and no page overflow. This test used a local harness outside the repository.
- Reviewed the changes and ran `git diff --check`. Automated verification excluded live Gemini and the full Compose walkthrough.

## Acceptance · 2026-12-24

The developer explicitly accepted F016, completing M2. Keep deterministic selection. Remaining limitations include ambiguous column aliases, undetectable gaps in uniformly spaced results and the lazy renderer bundle size warning. After the developer pushes and merges F016, the next discussion is F017 Investigation lifecycle.
