export function chartOptions(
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
