import { useEffect, useRef, useState } from "react";

type Kind = "BAR" | "LINE";
export type Chart = {
  types: Kind[];
  dimension: number;
  measure: number;
  reverseLine: boolean;
};

export const selectedKinds = new WeakMap<Chart, Kind>();

type Evidence = {
  rows: (string | null)[][];
  columns: { label: string }[];
  parameters: { type: string; value: string }[];
};

export function ResultChart({
  answer,
  chart,
}: {
  answer: Evidence;
  chart: Chart;
}) {
  const host = useRef<HTMLDivElement>(null);
  const [kind, setKind] = useState(chart.types?.[0]);
  const [failed, setFailed] = useState(false);
  const x = answer.columns[chart.dimension]?.label;
  const y = answer.columns[chart.measure]?.label;
  const dates = answer.parameters.filter(
    (p) => p.type === "DATE" || p.type === "TIMESTAMP",
  );

  useEffect(() => {
    const element = host.current;
    if (!element) return;
    let cancelled = false;
    let dispose: (() => void) | undefined;
    // Load ECharts only for eligible answers. A failed chunk must leave the table usable.
    import("./renderChart")
      .then(({ renderChart }) => {
        if (cancelled) return;
        const points = answer.rows.map((row) => ({
          label: row[chart.dimension],
          exact: row[chart.measure],
        }));
        if (kind === "LINE" && chart.reverseLine) points.reverse();
        dispose = renderChart(element, kind, points, () => setFailed(true));
      })
      .catch(() => {
        if (!cancelled) setFailed(true);
      });
    return () => {
      cancelled = true;
      dispose?.();
    };
  }, [answer, chart, kind, failed]);

  if (
    failed ||
    !x ||
    !y ||
    !Array.isArray(chart.types) ||
    !chart.types.length ||
    chart.types.some((t) => t !== "LINE" && t !== "BAR")
  )
    return null;
  return (
    <figure className="min-w-0 rounded-lg border border-slate-200 p-4">
      <figcaption className="flex flex-wrap items-center justify-between gap-2">
        <h4 className="font-medium break-all">
          {y.replaceAll("_", " ")} by {x.replaceAll("_", " ")}
        </h4>
        {chart.types.length > 1 && (
          <div
            role="group"
            aria-label="Chart type"
            className="flex rounded-lg bg-slate-100 p-1"
          >
            {chart.types.map((type) => (
              <button
                key={type}
                type="button"
                aria-pressed={kind === type}
                onClick={() => {
                  selectedKinds.set(chart, type);
                  setKind(type);
                }}
                className="cursor-pointer rounded-md px-3 py-1 text-sm text-slate-600 aria-pressed:bg-white aria-pressed:font-medium aria-pressed:text-primary aria-pressed:shadow-sm"
              >
                {type === "LINE" ? "Line" : "Bar"}
              </button>
            ))}
          </div>
        )}
      </figcaption>
      {dates.length > 0 && (
        <p className="mt-2 text-xs break-words text-slate-600">
          SQL date parameters · {dates.map((p) => p.value).join(" · ")}
        </p>
      )}
      <div
        ref={host}
        role="img"
        aria-label={`${kind === "LINE" ? "Line" : "Bar"} chart of ${y} by ${x}. Exact values in the table below.`}
        className="h-72 w-full"
      />
    </figure>
  );
}
