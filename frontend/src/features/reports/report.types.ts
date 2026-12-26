import type { Version } from "@/features/conversations/reporting";

export const reportLabels = {
  question: "Questions",
  findings: "Findings and explanations",
  definitions: "Definitions",
  assumptions: "Assumptions",
  clarifications: "Clarifications",
  sql: "SQL and parameters",
  tables: "Result tables",
  charts: "Charts",
};

export type Section = keyof typeof reportLabels;
export const reportSections = Object.keys(reportLabels) as Section[];
export function eligible(item: Version) {
  return item.type !== "FAILED" && item.type !== "UNCONFIRMED";
}

export type ReportProps = {
  view: Version;
  items: Version[];
  onExpired: () => void;
};
