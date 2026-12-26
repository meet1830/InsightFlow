// The report feature reads saved versions without mounting the conversation UI.
export { readVersion } from "./api/conversationApi";
export { selectedChartKind } from "./charts/chartSelection";
export {
  stops,
  type Chart,
  type Citation,
  type Kind,
  type TableResult,
  type Version,
} from "./model/answer.types";

export async function loadChartImage() {
  const { chartImage } = await import("./charts/chartRenderer");
  return chartImage;
}
