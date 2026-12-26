export type Entry = {
  id: string;
  term: string;
  definition: string;
  editor: string;
  changedAt: string;
  version: number;
};

export type Page = { alias: string; entries: Entry[]; hasNext: boolean };
export type Draft = { original?: Entry; term: string; definition: string };
