export type Kind = "BAR" | "LINE";
export type Chart = {
  types: Kind[];
  dimension: number;
  measure: number;
  reverseLine: boolean;
};

export type Progress = {
  state: string;
  stage?: string | null;
  revision: number;
};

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
