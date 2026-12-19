import { useEffect } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, get, isRecord } from "@/lib/api";

export type Row =
  { month: string; netInr: number } | { category: string; percent: number };
export type Answer = {
  plan: {
    schemaVersion: string;
    startInclusive: string;
    endExclusive: string;
    intent: "TREND" | "RANKING";
  };
  effectiveStates: string[];
  definition: string;
  unit: string;
  sql: string;
  rowCount: number;
};
export type Citation = {
  title: string;
  text: string;
  revision: number;
  source: string;
};
export type Snapshot = {
  analysisId: string;
  conversationId: string;
  question: string;
  turnNumber: number;
  sequence: number;
  active: boolean;
  stage: string;
  received: number;
  details: {
    message?: string;
    applied?: { parameter: string; value: string; origin: string }[];
    answer?: Answer;
    previous?: Answer;
    citation?: Citation;
    chart?: string;
    preview?: Row[];
  };
};

export function snapshot(value: unknown, id?: string): Snapshot {
  if (
    !isRecord(value) ||
    typeof value.analysisId !== "string" ||
    !/^\d+$/.test(value.analysisId) ||
    (id && value.analysisId !== id) ||
    typeof value.conversationId !== "string" ||
    !/^\d+$/.test(value.conversationId) ||
    typeof value.question !== "string" ||
    !Number.isSafeInteger(value.turnNumber) ||
    typeof value.active !== "boolean" ||
    !Number.isSafeInteger(value.sequence) ||
    !isRecord(value.details)
  )
    throw new Error("Invalid analysis");
  return value as Snapshot;
}

export async function post(
  path: string,
  csrf: string,
  question?: string,
  lastAnalysisId?: string,
) {
  const response = await fetch("/api/v1/analyses" + path, {
    method: "POST",
    headers: { "X-CSRF-TOKEN": csrf, "Content-Type": "application/json" },
    body: question ? JSON.stringify({ question, lastAnalysisId }) : undefined,
  });
  if (!response.ok) throw new ApiError(response);
  return snapshot(await response.json());
}

export function useAnalysis(turn?: Snapshot) {
  const id = turn?.analysisId;
  const cache = useQueryClient();
  const query = useQuery({
    queryKey: ["analysis", id],
    enabled: !!turn?.active,
    initialData: turn,
    queryFn: async () => snapshot(await get("analyses/" + id), id),
    structuralSharing: (previous, next) =>
      (previous as Snapshot | undefined)?.sequence !== undefined &&
      (previous as Snapshot).sequence > (next as Snapshot).sequence
        ? previous
        : next,
    refetchInterval: (q) => (q.state.data?.active ? 10000 : false),
  });
  const active = query.data?.active;
  useEffect(() => {
    if (!active) return;
    const source = new EventSource("/api/v1/analyses/" + id + "/events");
    const reconcile = () =>
      void cache.invalidateQueries({ queryKey: ["analysis", id] });
    source.onmessage = (event) => {
      try {
        const next = snapshot(JSON.parse(event.data), id);
        cache.setQueryData<Snapshot>(["analysis", id], (old) =>
          old && old.sequence >= next.sequence ? old : next,
        );
        if (!next.active) source.close();
      } catch {
        reconcile();
      }
    };
    source.onerror = reconcile;
    return () => source.close();
  }, [active, id, cache]);
  return query;
}
