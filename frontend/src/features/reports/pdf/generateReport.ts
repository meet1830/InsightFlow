import fontUrl from "@/assets/fonts/NotoSans-Regular.ttf?url";
import {
  type Chart,
  type Citation,
  type Kind,
  loadChartImage,
  stops,
  type TableResult,
  type Version,
} from "@/features/conversations/reporting";
import type { Section } from "@/features/reports/report.types";
import { jsPDF } from "jspdf";
import { autoTable } from "jspdf-autotable";

async function documentWithFont() {
  const response = await fetch(fontUrl);
  if (!response.ok) throw new Error("Font unavailable");
  const bytes = new Uint8Array(await response.arrayBuffer());
  let font = "";
  for (let i = 0; i < bytes.length; i += 8192)
    font += String.fromCharCode(...bytes.subarray(i, i + 8192));
  const doc = new jsPDF({
    unit: "mm",
    format: "a4",
    compress: true,
    putOnlyUsedFonts: true,
  });
  doc.addFileToVFS("NotoSans.ttf", btoa(font));
  doc.addFont("NotoSans.ttf", "NotoSans", "normal");
  doc.setFont("NotoSans");
  return doc;
}

function cite(cell: Citation) {
  return (
    cell.value +
    (cell.period ? " (" + cell.period + ")" : "") +
    " · Check " +
    cell.check +
    ", row " +
    cell.row
  );
}

export async function generateReport(
  answers: Version[],
  sections: Section[],
  signal?: AbortSignal,
  choices?: ReadonlyMap<Chart, Kind>,
) {
  const doc = await documentWithFont();
  const has = (section: Section) => sections.includes(section);
  let y = 16;
  let content = false;
  function reserve(height: number) {
    if (y + height > 280) {
      doc.addPage();
      y = 16;
    }
  }
  function text(value: string, heading = false) {
    doc
      .setFontSize(heading ? 13 : 10)
      .setTextColor(heading ? "#0f766e" : "#17283a");
    const lines: string[] = doc.splitTextToSize(value, 178);
    if (heading) reserve(14);
    for (const line of lines) {
      reserve(6);
      doc.text(line, 16, y + 4);
      y += heading ? 6 : 5;
    }
    y += 2;
  }
  function section(title: string, values: string[]) {
    if (!values.length) return;
    content = true;
    text(title, true);
    values.forEach((value) => text(value));
  }
  async function table(item: TableResult) {
    content = true;
    text(
      item.rows.length
        ? item.rows.length.toLocaleString() +
            " rows returned · 10,000 row limit · 30 second SQL timeout"
        : "No matching rows · 10,000 row limit · 30 second SQL timeout",
    );
    const head = [
      "Row",
      ...item.columns.map((c) => c.label + "\n" + c.postgresType),
    ];
    // Bound AutoTable's working set and yield between batches of a long result.
    for (
      let offset = 0;
      offset < Math.max(1, item.rows.length);
      offset += 500
    ) {
      signal?.throwIfAborted();
      reserve(24);
      autoTable(doc, {
        head: [head],
        body: item.rows
          .slice(offset, offset + 500)
          .map((row, i) => [
            "#" + (offset + i + 1),
            ...row.map((value) =>
              value === null ? "NULL" : value === "" ? "Empty text" : value,
            ),
          ]),
        margin: 16,
        startY: y,
        styles: {
          font: "NotoSans",
          fontStyle: "normal",
          fontSize: 8,
          cellPadding: 1.5,
          overflow: "linebreak",
        },
        headStyles: { fontStyle: "normal", fillColor: "#0f766e" },
        // Leave room for the repeated row number even with a very long cell.
        didParseCell({ cell }) {
          if (
            cell.text.some(
              (line) =>
                line.length > 60 &&
                (doc.getStringUnitWidth(line) * 8) / doc.internal.scaleFactor >
                  152,
            )
          )
            cell.styles.cellWidth = 156;
        },
        horizontalPageBreak: true,
        horizontalPageBreakRepeat: 0,
        rowPageBreak: "avoid",
      });
      y =
        (doc as jsPDF & { lastAutoTable: { finalY: number } }).lastAutoTable
          .finalY + 5;
      await new Promise((resolve) => setTimeout(resolve, 0));
    }
  }
  async function chart(item: TableResult) {
    const spec = item.chart!;
    const kind = choices?.get(spec) ?? spec.types[0];
    const points = item.rows.map((row) => ({
      label: row[spec.dimension],
      exact: row[spec.measure],
    }));
    if (
      !kind ||
      points.some(
        (p) => !p.label || !p.exact || !Number.isFinite(Number(p.exact)),
      )
    )
      throw new Error("Invalid chart");
    if (kind === "LINE" && spec.reverseLine) points.reverse();
    const chartImage = await loadChartImage();
    const image = chartImage(kind, points);
    reserve(91);
    const dates = item.parameters.filter(
      (p) => p.type === "DATE" || p.type === "TIMESTAMP",
    );
    text(
      (
        item.columns[spec.measure].label +
        " by " +
        item.columns[spec.dimension].label
      ).replaceAll("_", " "),
      true,
    );
    if (dates.length)
      text("SQL date parameters · " + dates.map((p) => p.value).join(" · "));
    reserve(68);
    doc.addImage(image, "PNG", 16, y, 178, 67.25);
    y += 71;
    content = true;
  }
  for (const [index, answer] of answers.entries()) {
    signal?.throwIfAborted();
    if (index) {
      doc.addPage();
      y = 16;
    }
    text("InsightFlow   /   Response " + answer.version, true);
    if (has("question")) section("Question", [answer.question]);
    if (has("findings") && answer.changes)
      section("What changed", answer.changes);
    if (answer.type === "EXPLANATION" && has("findings"))
      section("Explanation of the saved answer", [answer.detail!]);
    if (answer.type === "CLARIFICATION" && has("clarifications"))
      section("Clarification", [answer.clarification!]);
    if (answer.type !== "TABLE" && answer.type !== "DEFINITION") continue;
    if (answer.type === "TABLE" && answer.proposal && has("definitions")) {
      const p = answer.proposal;
      section("Rule from this question", [
        p.term + " — " + p.definition,
        ...(p.previous &&
        !answer.glossaryDecision &&
        answer.version === answer.latestVersion
          ? ["Previous definition: " + p.previous.definition]
          : []),
      ]);
      if (answer.glossaryDecision)
        text(
          answer.glossaryDecision === "USE_ONCE"
            ? "Used once. The shared glossary was unchanged."
            : "Saved to the shared glossary.",
        );
    }
    const investigation =
      answer.type === "TABLE" ? answer.investigation : undefined;
    if (investigation) {
      const { stop, following, findings, clarification } = investigation;
      if (clarification && has("clarifications"))
        section("Clarification", [clarification]);
      text(
        stop.endsWith("_FAILED")
          ? "Check " +
              (following.length + 2) +
              " failed. " +
              stops[stop] +
              " The investigation is incomplete. Earlier results cannot confirm the failed check."
          : stops[stop],
      );
      if (findings) {
        if (has("findings")) {
          section(
            "Measured findings",
            findings.measured.map(
              (m) =>
                m.label +
                " " +
                (m.earlier
                  ? m.direction + " from " + cite(m.earlier) + " to "
                  : "was ") +
                cite(m.current),
            ),
          );
          if (findings.hypothesis)
            section("Hypothesis to test", [findings.hypothesis]);
        }
        if (findings.limitations.length) {
          text("Limitations", true);
          findings.limitations.forEach((limit) => text(limit));
        }
      }
    }
    for (const [i, item] of [
      answer,
      ...(investigation?.following ?? []),
    ].entries()) {
      if (item.type === "TABLE" && item.check) {
        text("Check " + (i + 1) + " · " + item.check.purpose, true);
        if (item.check.dependsOn)
          text("Based on check " + item.check.dependsOn);
      }
      if (has("definitions"))
        section(
          "Shared glossary",
          item.definitions.map((d) => d.term + " — " + d.definition),
        );
      if (item.type !== "TABLE") continue;
      if (has("assumptions"))
        section(
          "Model assumptions",
          item.assumptions.length ? item.assumptions : ["None stated"],
        );
      if (has("clarifications") && item.clarificationPoints)
        section("Points to clarify", item.clarificationPoints);
      if (item.truncated)
        text(
          "Partial results · Only the first 10,000 rows are shown. Totals from this preview may be incomplete.",
        );
      if (has("charts") && item.chart && !item.truncated) await chart(item);
      if (has("tables")) await table(item);
      if (has("sql")) {
        section("SQL, dates and filters", [item.sql]);
        section(
          "Bound values in placeholder order",
          item.parameters.length
            ? item.parameters.map(
                (p, i) =>
                  i + 1 + ". " + p.type + " · " + JSON.stringify(p.value),
              )
            : ["None"],
        );
      }
    }
  }
  return content ? doc.output("blob") : null;
}
