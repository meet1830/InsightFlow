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
  function paint() {
    plot.setOption(
      options(kind, points, document.documentElement.dataset.theme === "dark"),
    );
  }
  const theme = new MutationObserver(paint);
  const dispose = () => {
    theme.disconnect();
    observer.disconnect();
    plot.dispose();
  };
  try {
    paint();
    theme.observe(document.documentElement, {
      attributes: true,
      attributeFilter: ["data-theme"],
    });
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
  dark = false,
  report = false,
) {
  const label = dark ? "#bdbdbd" : report ? "#495b59" : "#525252";
  return {
    animation: false,
    grid: { left: 12, right: 18, top: 30, bottom: 12, containLabel: true },
    xAxis: {
      type: "category",
      data: points.map((p) => p.label),
      axisLabel: {
        color: label,
        hideOverlap: true,
        width: 90,
        overflow: "truncate",
      },
    },
    yAxis: {
      type: "value",
      scale: false,
      axisLabel: { color: label },
      splitLine: {
        lineStyle: { color: dark ? "#333333" : report ? "#e3ebe8" : "#e5e5e5" },
      },
    },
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
        color: dark ? "#d4d4d4" : report ? "#0f766e" : "#303030",
        itemStyle: { borderRadius: kind === "BAR" ? [4, 4, 0, 0] : 0 },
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
    plot.setOption(options(kind, points, false, true));
    return plot.getDataURL({
      type: "png",
      pixelRatio: 2,
      backgroundColor: "#ffffff",
    });
  } finally {
    plot.dispose();
  }
}
