import { useEffect, useRef } from "react";
import { init, use as register } from "echarts/core";
import { LineChart, BarChart } from "echarts/charts";
import { GridComponent, TooltipComponent } from "echarts/components";
import { SVGRenderer } from "echarts/renderers";
import type { Row } from "./analysis";
register([LineChart, BarChart, GridComponent, TooltipComponent, SVGRenderer]);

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
export default function Chart({
  rows,
  trend,
}: {
  rows: Row[];
  trend: boolean;
}) {
  const node = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const chart = init(node.current!, undefined, { renderer: "svg" });
    const { labels, values } = points(rows);
    chart.setOption({
      color: ["#10776d"],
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
          name: trend ? "Net revenue (INR)" : "Return rate (%)",
          type: trend ? "line" : "bar",
          data: values,
          symbolSize: 9,
          barMaxWidth: 50,
          lineStyle: { width: 3 },
          connectNulls: false,
        },
      ],
    });
    const observer = new ResizeObserver(() => chart.resize());
    observer.observe(node.current!);
    return () => {
      observer.disconnect();
      chart.dispose();
    };
  }, [rows, trend]);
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
