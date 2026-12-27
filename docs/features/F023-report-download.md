# F023 · Report download

**Done · 2026-12-25** · [M4 Deliver and verify](../ROADMAP.md#m4--deliver-and-verify) · [R1 and R6](../REQUIREMENTS.md)

## Goal and dependencies

An analyst can download a readable report for the exact answer version open in private history. A later revision, glossary edit or data change must leave the original evidence intact.

No M4 prerequisite. Reuse the owner-scoped version lookup in `QuestionService.read`, [F016 saved tables](F016-charts-and-evidence.md), [F020 findings and citations](F020-evidence-backed-findings.md) and [F021 version history](F021-conversational-reanalysis.md). The existing `QuestionApiTest` covers private reads, including an administrator from another account, and retained checks after failure.

## Developer direction · 2026-12-25

Export PDF. Preserve the response as given, including charts and complete saved tables. Discard the earlier 10-row preview proposal. Let the analyst select individual question and response pairs or all in one conversation. The developer chose browser generation and agreed to the interaction below, including shared section controls. The developer approved direct PDF Blob generation for download and potential reuse in F024. Developer approved jsPDF and AutoTable for direct downloads with paginated wide tables.

## Agreed interaction

- Open Download PDF with the viewed response selected. Offer Current, All and Selected. Show version number and question text so repeated questions and retries are distinguishable. Export in conversation order. Pin exact version numbers when the dialog opens.
- Include complete responses by default. A collapsed Customize panel can apply one set of checkboxes to the export. Group question, findings and hypotheses, definitions, assumptions, clarification points, SQL and bindings, tables, and charts. Keep version labels and relevant failure, limitation and truncation notices attached. Reject an empty report. Reset options on the next export.
- Permit partial investigations with their original warnings and successful checks. Include completed clarification and definition exchanges for context. Show unavailable running, failed and cancelled attempts as disabled. Selecting questions is independent of partial evidence within a response.
- Per-response overrides add state and validation for every combination. Defer them unless mixed selections are common. The smallest alternative is whole responses only.

## Rendering and access

Load the selected versions through owner-scoped application services. Stop the export if any selected version is missing, foreign or ineligible. Never rerun analysis. Preserve original wording, values, check details and row order across all UI pages. Reflow for paper without clipping. Use the saved default chart for historical answers and the active type for the viewed answer when available.

Lazy-load [jsPDF](https://github.com/parallax/jsPDF) and [AutoTable](https://github.com/simonbengtsson/jsPDF-AutoTable). Generate selectable text and tables directly from saved data. Repeat headers and row identifiers across page splits. Embed a font covering ₹. Render charts with Canvas using the same ECharts options as the workspace SVG at report dimensions and convert only the charts to high-resolution PNG. Produce one Blob for download.

[pdfmake](https://github.com/bpampuch/pdfmake) offers declarative layout and SVG support. AutoTable's explicit horizontal page breaks with repeated columns favor wide analytics results, at the cost of more manual text layout. Native print cannot return the PDF bytes to the app.

S3 is a candidate for F024 only. Keep email in the roadmap. Resolve recipient verification, handling of untrusted uploads, ownership, retention and retry behavior during F024 design.

## Acceptance checks

1. Select nonadjacent versions including repeated questions, then all. Verify order, no duplicates and no newly appended turn. Check a partial investigation and a clarification exchange.
2. Compare the default PDF against the full saved responses, including SQL, bindings, citations, charts, ₹, wide columns and the final row of a 10,000-row table. Confirm chart failures are visible and never silently omit a requested chart.
3. Deselect SQL once and verify it disappears throughout without changing saved answers. Test empty selections.
4. Change Alice's ₹50,000 threshold to ₹75,000 and change the data. Reopen the original after reanalysis. Verify original evidence and wording with no analytics, glossary or model calls.
5. Test anonymous, deactivated and foreign access including another administrator. Reject mixed invalid selections without leaking content. Retry rendering failure without a new investigation.

## Implementation and trade-offs

`ReportDownload.tsx` loads other versions only for multi-response selection. It retains summaries for the list, then reads each chosen version again before export. This costs extra GETs on long threads but checks current access even when the workspace has stale data. A failed read stops the download. The shared `savedAnswer.ts` validator checks the version structure and finding citations. No new server endpoint, model call, analytics execution or report storage is involved.

`report.ts` loads [Noto Sans Regular](https://github.com/notofonts/noto-fonts/blob/main/hinted/ttf/NotoSans/NotoSans-Regular.ttf) with its OFL notice in `public/NotoSans-LICENSE.txt`. It feeds AutoTable up to 500 rows at a time, yields between batches and returns one PDF Blob. Browser memory still grows with the selected snapshots and document. Very large exports can pause the UI. Glyph coverage depends on the embedded font. Charts are static images. No email or upload is implemented.

## Automated verification · 2026-12-25

- Passed `cd frontend && npm run verify` including type checking, lint, formatting, 55 tests and production build. New tests cover version order, filtering, 401/403/404, retry, empty content and a 501-row Blob. Initial dialog mock and lint failures were corrected. Vite warned about the lazy 541 kB chart chunk. Rebuilt with `npm run build` and checked the font license in dist.
- Passed `cd backend/insightflow-app && ./mvnw -o -B -ntp -Dtest=QuestionApiTest test` with 56 tests and no skips. No backend code changed.
- Passed a local Playwright check in headless Chrome with Vite and synthetic API responses. Downloaded all three responses including a chart, a 30-column table with a long cell and 10,000 two-column rows. PDF.js found all 10,000 distinct product IDs, the last wide column, long cell ending, ₹50,000, truncation warning and one chart image. No extracted text crossed the right-edge check. One run produced 260 pages and 721,711 bytes in 1.30 seconds from Save PDF to reading the download. A 50 ms timer sampled up to 118 MB of JS heap for the tab and a 329 ms maximum interval between samples. These are local observations, not capacity limits.
- Passed `git diff --check`. Automated checks did not use a live model or exercise the full stack together.

## Manual checklist

1. From the repository root run `docker compose up --build`. Follow the [demo setup](../DEVELOPMENT.md#run-the-demo) and open an existing analyst conversation at http://localhost:8081. Fresh analysis requires the configured model. Try “Show the top five products by units sold across completed orders” and reply “Break that down by month”.
2. Open **Download PDF** on an earlier response. Save with defaults. Compare its chart, question, SQL, parameters, rows, assumptions and definitions with the workspace. Switch chart type if available and repeat.
3. Try **Entire conversation** and **Selected responses**. Clear SQL under **Customize report content**. Confirm chronological order, no SQL and retained warnings. Reopen to check defaults reset.
4. Perform the threshold and access checks above. For a failure experiment, open the dialog, switch DevTools to offline and save. Expect an error and no file. Restore connectivity and retry. Network requests should read saved versions and assets only.

**Interview question.** Why recheck owner access for each saved version on export, and what can the server still guarantee once a PDF has been downloaded?

## Acceptance · 2026-12-25

The developer accepted F023 and requested a local commit. Long conversations still require multiple reads and large exports can pause the browser. Revisit these costs during F025. The developer will push and merge before F024 Email delivery.
