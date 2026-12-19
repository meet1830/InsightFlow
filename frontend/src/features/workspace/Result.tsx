import { lazy, Suspense, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { get } from "@/lib/api";
import { Button } from "@/components/ui/button";
import type { Row, Answer, Citation } from "./analysis";
const Chart = lazy(() => import("./Chart"));

function label(row: Row) {
  return "month" in row ? row.month.slice(0, 7) : row.category;
}
function value(row: Row) {
  return "netInr" in row
    ? row.netInr.toLocaleString("en-IN", { style: "currency", currency: "INR" })
    : row.percent.toFixed(2) + "%";
}
export function Rows({ rows }: { rows: Row[] }) {
  if (!rows.length) return null;
  const trend = "month" in rows[0];
  return (
    <table className="w-full text-left text-sm tabular-nums">
      <thead>
        <tr>
          <th className="p-3">{trend ? "Month" : "Category"}</th>
          <th className="p-3 text-right">
            {trend ? "Net revenue (INR)" : "Return rate (%)"}
          </th>
        </tr>
      </thead>
      <tbody>
        {rows.map((row, i) => (
          <tr key={i} className="border-t border-slate-200">
            <td className="p-3">{label(row)}</td>
            <td className="p-3 text-right">{value(row)}</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}

export function Definition({ citation }: { citation: Citation }) {
  return (
    <section className="space-y-2 break-words">
      <h3 className="font-semibold">{citation.title}</h3>
      <p>{citation.text}</p>
      <p className="text-sm text-slate-600">
        Definition v{citation.revision} · {citation.source}
      </p>
    </section>
  );
}

export function Result({
  id,
  answer,
  previous,
  chart,
  citation,
}: {
  id: string;
  answer: Answer;
  previous?: Answer;
  chart?: string;
  citation?: Citation;
}) {
  const { plan } = answer;
  const rowCount = answer.rowCount + (previous?.rowCount ?? 0);
  const trend = plan.intent === "TREND";
  const chartable =
    rowCount > 0 && rowCount <= 100 && chart === (trend ? "LINE" : "BAR");
  const [view, setView] = useState(
    chartable ? "Chart" : rowCount ? "Table" : "Sources",
  );
  const [offset, setOffset] = useState(0);
  const page = useQuery({
    queryKey: ["rows", id, offset],
    enabled: rowCount > 0,
    queryFn: async () =>
      (await get("analyses/" + id + "/rows?offset=" + offset)) as Row[],
  });
  const rows = page.data;
  const first = rows?.[0];
  const views = [
    ...(chartable ? ["Chart"] : []),
    ...(rowCount ? ["Table"] : []),
    "SQL",
    "Sources",
  ];
  return (
    <div className="space-y-4">
      <p className="text-sm text-slate-600">
        {answer.effectiveStates.join(", ")} · {plan.startInclusive} to{" "}
        {plan.endExclusive} (exclusive) · {answer.unit}
      </p>
      {previous && (
        <p className="text-sm text-slate-600">
          Previous year · {previous.plan.startInclusive} to{" "}
          {previous.plan.endExclusive} (exclusive) · {previous.rowCount} months
          with data
        </p>
      )}
      {first && !previous && (
        <p>
          {rowCount} {trend ? "months with data" : "ranked categories"}.{" "}
          {offset
            ? "First on this page"
            : trend
              ? "First reported month"
              : "Highest return rate"}{" "}
          —{" "}
          <strong>
            {label(first)} · {value(first)}
          </strong>
        </p>
      )}
      <div className="flex flex-wrap gap-2 border-b border-slate-200">
        {views.map((name) => (
          <button
            key={name}
            aria-pressed={view === name}
            onClick={() => setView(name)}
            className="cursor-pointer border-b-2 border-transparent px-3 py-2 text-sm font-medium aria-pressed:border-teal-700 aria-pressed:text-teal-800"
          >
            {name}
          </button>
        ))}
      </div>
      {view === "SQL" ? (
        <pre className="overflow-auto rounded-lg bg-slate-900 p-4 text-xs text-white">
          {answer.sql}
          {previous && "\n\n-- Previous year\n" + previous.sql}
        </pre>
      ) : view === "Sources" ? (
        <div className="space-y-2 break-words">
          {citation ? (
            <Definition citation={citation} />
          ) : (
            <>
              <h3 className="font-semibold">
                {trend ? "Net revenue" : "Unit return rate"}
              </h3>
              <p>{answer.definition}</p>
            </>
          )}
          <p className="text-sm text-slate-500">
            Analytics schema · {plan.schemaVersion}
          </p>
        </div>
      ) : page.isError ? (
        <p role="alert">
          Rows unavailable.{" "}
          <button onClick={() => void page.refetch()}>Retry</button>
        </p>
      ) : !rows ? (
        "Loading rows…"
      ) : view === "Chart" ? (
        <Suspense fallback="Loading chart…">
          <Chart
            rows={rows}
            trend={trend}
            split={previous ? answer.rowCount : undefined}
          />
        </Suspense>
      ) : (
        <>
          {previous ? (
            <>
              {offset < answer.rowCount && (
                <>
                  <h3>Selected period</h3>
                  <Rows rows={rows.slice(0, answer.rowCount - offset)} />
                </>
              )}
              {offset + rows.length > answer.rowCount && (
                <>
                  <h3>Previous year</h3>
                  <Rows
                    rows={rows.slice(Math.max(0, answer.rowCount - offset))}
                  />
                </>
              )}
            </>
          ) : (
            <Rows rows={rows} />
          )}
          {rowCount > 100 && (
            <div className="flex justify-between">
              <Button
                disabled={!offset}
                onClick={() => setOffset(offset - 100)}
              >
                Previous
              </Button>
              <p>
                {offset + 1}–{offset + rows.length} of {rowCount}
              </p>
              <Button
                disabled={offset + rows.length >= rowCount}
                onClick={() => setOffset(offset + 100)}
              >
                Next
              </Button>
            </div>
          )}
        </>
      )}
    </div>
  );
}
