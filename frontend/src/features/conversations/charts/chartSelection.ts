import {
  type Chart,
  type Kind,
} from "@/features/conversations/model/answer.types";

const selectedKinds = new WeakMap<Chart, Kind>();
// Match the selected presentation to the lifetime of the saved chart.
export function selectChartKind(chart: Chart, kind: Kind) {
  selectedKinds.set(chart, kind);
}

export function selectedChartKind(chart: Chart) {
  return selectedKinds.get(chart);
}
