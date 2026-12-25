import type { Progress } from "./Investigation";
import type { Chart } from "./ResultChart";
type Definition = { id: string; term: string; definition: string };
export type Answer = {
  id: string;
  question: string;
  definitions: Definition[];
} & ({ type: "DEFINITION" } | TableResult);
export type Decision = "USE_ONCE" | "ADD" | "REPLACE";
type Proposal = {
  term: string;
  definition: string;
  previous?: Definition | null;
};
export type Citation = {
  check: number;
  row: number;
  column: number;
  value: string;
  period?: string | null;
};
export type Findings = {
  measured: {
    label: string;
    current: Citation;
    earlier?: Citation | null;
    direction?: "rose" | "fell" | "held steady" | null;
  }[];
  hypothesis?: string | null;
  limitations: string[];
};
export const stops = {
  VALIDATION_FAILED: "The query failed validation.",
  EXECUTION_FAILED: "The query could not run.",
  REPAIR_FAILED: "The correction repeated a failed query.",
  FINISH: "Investigation complete",
  REVIEW_FAILED:
    "The model returned an invalid review. The completed checks are available below. Retry to request a new analysis.",
  INSUFFICIENT: "Insufficient evidence to continue.",
  REPEATED: "Stopped because the next query repeated an earlier check.",
  EMPTY: "No matching rows. The investigation stopped without assuming zero.",
  BUDGET: "Check limit reached. The investigation is incomplete.",
  CLARIFICATION: "Reply to confirm the scope or supply missing context.",
};
export type TableResult = {
  check?: { purpose: string; dependsOn?: number | null };
  investigation?: {
    stop: keyof typeof stops;
    findings?: Findings | null;
    clarification?: string | null;
    following: (Answer & TableResult)[];
  };
  chart?: Chart;
  proposal?: Proposal;
  glossaryDecision?: Decision | null;
  clarificationPoints?: string[];
  type: "TABLE";
  columns: { label: string; postgresType: string }[];
  rows: (string | null)[][];
  truncated: boolean;
  sql: string;
  parameters: { type: string; value: string }[];
  assumptions: string[];
};

function validFindings(answer: TableResult) {
  const findings = answer.investigation?.findings;
  if (findings == null) return true;
  const tables = [answer, ...(answer.investigation?.following ?? [])];
  function matches(cell: Citation, label: string) {
    const table = tables[cell?.check - 1];
    return (
      !!table &&
      !table.truncated &&
      Number.isInteger(cell.check) &&
      Number.isInteger(cell.row) &&
      Number.isInteger(cell.column) &&
      typeof cell.value === "string" &&
      (cell.period == null || typeof cell.period === "string") &&
      table.columns?.[cell.column - 1]?.label === label &&
      table.rows?.[cell.row - 1]?.[cell.column - 1] === cell.value
    );
  }
  return (
    Array.isArray(findings.measured) &&
    findings.measured.every(
      (item) =>
        typeof item?.label === "string" &&
        matches(item.current, item.label) &&
        (item.earlier == null
          ? item.direction == null
          : matches(item.earlier, item.label) &&
            item.earlier.check === item.current.check &&
            item.earlier.column === item.current.column &&
            ["rose", "fell", "held steady"].includes(item.direction ?? "")),
    ) &&
    (findings.hypothesis == null || typeof findings.hypothesis === "string") &&
    Array.isArray(findings.limitations) &&
    findings.limitations.every((text) => typeof text === "string")
  );
}

export type Version = {
  changes?: string[];
  progress?: Progress | null;
  version: number;
  latestVersion: number;
} & (
  | Answer
  | {
      id: string;
      question: string;
      type: "EXPLANATION" | "FAILED" | "UNCONFIRMED" | "CLARIFICATION";
      detail?: string;
      clarification?: string;
    }
);

export function validVersion(data: Version): boolean {
  if (
    typeof data?.id !== "string" ||
    (data.changes !== undefined &&
      (!Array.isArray(data.changes) ||
        data.changes.some((item) => typeof item !== "string"))) ||
    typeof data.question !== "string" ||
    !Number.isInteger(data.version) ||
    !Number.isInteger(data.latestVersion) ||
    data.version < 1 ||
    data.latestVersion < data.version
  )
    return false;
  if (data.type === "FAILED" || data.type === "EXPLANATION")
    return typeof data.detail === "string";
  if (data.type === "CLARIFICATION")
    return typeof data.clarification === "string";
  if (data.type === "UNCONFIRMED") return true;
  if (
    !("definitions" in data) ||
    !Array.isArray(data.definitions) ||
    !data.definitions.every(
      (entry) =>
        typeof entry?.id === "string" &&
        typeof entry.term === "string" &&
        typeof entry.definition === "string",
    )
  )
    return false;
  return data.type === "DEFINITION"
    ? data.definitions.length > 0
    : data.type === "TABLE" &&
        (data.investigation === undefined ||
          (typeof data.check?.purpose === "string" &&
            Object.hasOwn(stops, data.investigation?.stop) &&
            (data.investigation.clarification == null ||
              typeof data.investigation.clarification === "string") &&
            Array.isArray(data.investigation.following) &&
            data.investigation.following.length <= 2 &&
            data.investigation.following.every(
              (item) =>
                item?.type === "TABLE" &&
                item.investigation === undefined &&
                typeof item.check?.purpose === "string" &&
                validVersion({
                  ...item,
                  version: data.version,
                  latestVersion: data.latestVersion,
                }),
            ) &&
            validFindings(data))) &&
        typeof data.sql === "string" &&
        Array.isArray(data.columns) &&
        Array.isArray(data.rows) &&
        Array.isArray(data.parameters) &&
        Array.isArray(data.assumptions) &&
        data.assumptions.every((item) => typeof item === "string") &&
        (data.clarificationPoints === undefined ||
          (Array.isArray(data.clarificationPoints) &&
            data.clarificationPoints.every(
              (item) => typeof item === "string",
            ))) &&
        (data.glossaryDecision == null ||
          ["USE_ONCE", "ADD", "REPLACE"].includes(data.glossaryDecision)) &&
        (data.proposal === undefined ||
          (typeof data.proposal?.term === "string" &&
            typeof data.proposal.definition === "string" &&
            (data.proposal.previous == null ||
              typeof data.proposal.previous.definition === "string"))) &&
        typeof data.truncated === "boolean";
}
