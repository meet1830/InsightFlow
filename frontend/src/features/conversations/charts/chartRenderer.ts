import { chartOptions } from "@/features/conversations/charts/chartOptions";
import { BarChart, LineChart } from "echarts/charts";
import { GridComponent, TooltipComponent } from "echarts/components";
import { init, use as registerCharts } from "echarts/core";
import { CanvasRenderer, SVGRenderer } from "echarts/renderers";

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
      chartOptions(
        kind,
        points,
        document.documentElement.dataset.theme === "dark",
      ),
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
    plot.setOption(chartOptions(kind, points, false, true));
    return plot.getDataURL({
      type: "png",
      pixelRatio: 2,
      backgroundColor: "#ffffff",
    });
  } finally {
    plot.dispose();
  }
}
