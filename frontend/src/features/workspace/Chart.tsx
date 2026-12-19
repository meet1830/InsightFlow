import { useEffect, useRef } from "react";
import { init, use as register } from "echarts/core";
import { LineChart, BarChart } from "echarts/charts";
import {
  LegendComponent,
  GridComponent,
  TooltipComponent,
} from "echarts/components";
import { SVGRenderer } from "echarts/renderers";
import type { Row } from "./analysis";
register([
  LineChart,
  BarChart,
  LegendComponent,
  GridComponent,
  TooltipComponent,
  SVGRenderer,
]);

export function points(rows: Row[]) {
  const labels: string[] = [];
  const values: (number | null)[] = [];
  let previous: number | undefined;
  for (const row of rows) {
    if ("month" in row) {
      const month =
        Number(row.month.slice(0, 4)) * 12 + Number(row.month.slice(5, 7));
      if (previous !== undefined && month > previous + 1) {
        labels.push("…");
        values.push(null);
      }
      previous = month;
      labels.push(row.month.slice(0, 7));
      values.push(row.netInr);
    } else {
      labels.push(row.category);
      values.push(row.percent);
    }
  }
  return { labels, values };
}
export function comparisonPoints(rows: Row[], split: number) {
  const months = new Map<number, [number | null, number | null]>();
  rows.forEach((row, i) => {
    if (!("month" in row)) throw new Error("Monthly data expected");
    const side = i < split ? 0 : 1;
    const key =
      (Number(row.month.slice(0, 4)) + side) * 12 +
      Number(row.month.slice(5, 7)) -
      1;
    const pair = months.get(key) ?? [null, null];
    pair[side] = row.netInr;
    months.set(key, pair);
  });
  const labels: string[] = [],
    values: (number | null)[] = [],
    prior: (number | null)[] = [];
  let last: number | undefined;
  for (const key of [...months.keys()].sort((a, b) => a - b)) {
    if (last !== undefined && key > last + 1) {
      labels.push("…");
      values.push(null);
      prior.push(null);
    }
    labels.push(
      String(Math.floor(key / 12)).padStart(4, "0") +
        "-" +
        String((key % 12) + 1).padStart(2, "0"),
    );
    const pair = months.get(key)!;
    values.push(pair[0]);
    prior.push(pair[1]);
    last = key;
  }
  return { labels, values, prior };
}

export default function Chart({
  rows,
  trend,
  split,
}: {
  rows: Row[];
  trend: boolean;
  split?: number;
}) {
  const node = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const chart = init(node.current!, undefined, { renderer: "svg" });
    const comparison =
      split === undefined ? undefined : comparisonPoints(rows, split);
    const { labels, values } = comparison ?? points(rows);
    chart.setOption({
      color: ["#10776d", "#b45309"],
      legend: { show: !!comparison },
      tooltip: { trigger: "axis", renderMode: "richText" },
      grid: { top: 35, left: 12, right: 20, bottom: 12, containLabel: true },
      xAxis: {
        type: "category",
        data: labels,
        axisLabel: { hideOverlap: true, rotate: trend ? 0 : 25 },
      },
      yAxis: {
        type: "value",
        name: trend ? "INR" : "%",
        splitLine: { lineStyle: { color: "#e6eeec" } },
      },
      series: [
        {
          name: comparison
            ? "Selected period"
            : trend
              ? "Net revenue (INR)"
              : "Return rate (%)",
          type: trend ? "line" : "bar",
          data: values,
          symbolSize: 9,
          barMaxWidth: 50,
          lineStyle: { width: 3 },
          connectNulls: false,
        },
        ...(comparison
          ? [
              {
                type: "line",
                name: "Previous year",
                data: comparison.prior,
                symbolSize: 8,
                connectNulls: false,
              },
            ]
          : []),
      ],
    });
    const observer = new ResizeObserver(() => chart.resize());
    observer.observe(node.current!);
    return () => {
      observer.disconnect();
      chart.dispose();
    };
  }, [rows, trend, split]);
  return (
    <div
      ref={node}
      className="h-80 w-full"
      role="img"
      aria-label={
        trend
          ? "Monthly net revenue in INR"
          : "Category return rates in percent"
      }
    />
  );
}
