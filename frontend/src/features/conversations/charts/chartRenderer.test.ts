import { renderChart } from "@/features/conversations/charts/chartRenderer";
import { expect, it, vi } from "vitest";

const plot = vi.hoisted(() => ({
  setOption: vi.fn(),
  resize: vi.fn(),
  dispose: vi.fn(),
}));
vi.mock("echarts/core", () => ({ init: () => plot, use: vi.fn() }));

it("renders tooltip labels as inert text and preserves decimal places", () => {
  const observer = { observe: vi.fn(), disconnect: vi.fn() };
  vi.stubGlobal(
    "ResizeObserver",
    class {
      constructor() {
        return observer;
      }
    },
  );
  try {
    const label = "<img src=x>";
    const dispose = renderChart(
      document.createElement("div"),
      "BAR",
      [
        { label, exact: "12.30" },
        { label: "Zero", exact: "0" },
      ],
      vi.fn(),
    );
    const options = plot.setOption.mock.calls[0][0];
    expect(options.series[0].data).toEqual([12.3, 0]);
    const tooltip = options.tooltip.formatter([{ dataIndex: 0 }]);
    expect(tooltip.textContent).toBe("<img src=x> · 12.30");
    expect(tooltip.children.length).toBe(0);
    dispose();
    expect(observer.disconnect).toHaveBeenCalledOnce();
    expect(plot.dispose).toHaveBeenCalledOnce();
  } finally {
    vi.unstubAllGlobals();
  }
});
