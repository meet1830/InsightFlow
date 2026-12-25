import { init, use as registerCharts } from "echarts/core";
import { BarChart, LineChart } from "echarts/charts";
import { GridComponent, TooltipComponent } from "echarts/components";
import { SVGRenderer, CanvasRenderer } from "echarts/renderers";

registerCharts([
  BarChart,
  LineChart,
  GridComponent,
  TooltipComponent,
  SVGRenderer,
  CanvasRenderer,
]);

export function renderChart(
  element: HTMLElement,
  kind: "LINE" | "BAR",
  points: { label: string | null; exact: string | null }[],
  onFailure: () => void,
) {
  if (
    points.some(
      ({ label, exact }) => !label || !exact || !Number.isFinite(Number(exact)),
    )
  )
    throw new Error("Invalid plot data");
  const plot = init(element, undefined, { renderer: "svg" });
  const observer = new ResizeObserver(() => {
    try {
      plot.resize();
    } catch {
      onFailure();
    }
  });
  const dispose = () => {
    observer.disconnect();
    plot.dispose();
  };
  try {
    plot.setOption(options(kind, points));
    observer.observe(element);
    return dispose;
  } catch (error) {
    dispose();
    throw error;
  }
}

function options(
  kind: "LINE" | "BAR",
  points: { label: string | null; exact: string | null }[],
) {
  return {
    animation: false,
    grid: { left: 12, right: 18, top: 30, bottom: 12, containLabel: true },
    xAxis: {
      type: "category",
      data: points.map((p) => p.label),
      axisLabel: { hideOverlap: true, width: 90, overflow: "truncate" },
    },
    yAxis: { type: "value", scale: false },
    tooltip: {
      trigger: "axis",
      confine: true,
      formatter: (items: { dataIndex: number }[]) => {
        const point = points[items[0].dataIndex];
        const text = document.createElement("span");
        text.textContent = point.label + " · " + point.exact;
        return text;
      },
    },
    series: [
      {
        type: kind === "LINE" ? "line" : "bar",
        color: "#0f766e",
        barMaxWidth: 50,
        data: points.map((p) => Number(p.exact)),
      },
    ],
  };
}

export function chartImage(
  kind: "LINE" | "BAR",
  points: { label: string | null; exact: string | null }[],
) {
  const host = document.createElement("div");
  const plot = init(host, undefined, {
    renderer: "canvas",
    width: 900,
    height: 340,
    devicePixelRatio: 2,
  });
  try {
    plot.setOption(options(kind, points));
    return plot.getDataURL({
      type: "png",
      pixelRatio: 2,
      backgroundColor: "#ffffff",
    });
  } finally {
    plot.dispose();
  }
}
