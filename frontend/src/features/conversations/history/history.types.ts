export const historyLabels = {
  TABLE: "Table",
  EXPLANATION: "Explanation",
  DEFINITION: "Definition",
  FAILED: "Failed",
  UNCONFIRMED: "Unconfirmed",
  CLARIFICATION: "Needs clarification",
};

export type Summary = {
  id: string;
  matchVersion?: number;
  question: string;
  type: keyof typeof historyLabels;
  state?: string | null;
  savedAt: string | null;
};

export type HistoryProps = {
  onExpired: () => void;
  onOpen: (summary: Summary) => void;
  selected?: string;
  disabled: boolean;
  revision: number;
};
