import { loadHistory } from "@/features/conversations/api/historyApi";
import type { Summary } from "@/features/conversations/history/history.types";
import { useEffect, useRef, useState } from "react";

export function useConversationHistory(query: string, onExpired: () => void) {
  const pane = useRef<HTMLElement>(null);
  const end = useRef<HTMLDivElement>(null);
  const [items, setItems] = useState<Summary[]>([]);
  const [next, setNext] = useState<string | null>(null);
  const [request, setRequest] = useState<{ cursor: string | null } | null>({
    cursor: null,
  });
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    if (!request) return;
    const { cursor } = request;
    const controller = new AbortController();
    const { signal } = controller;
    async function load() {
      try {
        const page = await loadHistory(query, cursor, signal);
        if (signal.aborted) return;
        setItems((previous) =>
          Array.from(
            new Map(
              [...previous, ...page.items].map((item) => [item.id, item]),
            ).values(),
          ),
        );
        setNext(page.nextCursor ?? null);
      } catch (error) {
        if (
          !signal.aborted &&
          error instanceof Response &&
          [401, 403].includes(error.status)
        )
          return onExpired();
        if (!signal.aborted) setFailed(true);
      } finally {
        if (!signal.aborted) setRequest(null);
      }
    }
    void load();
    return () => controller.abort();
  }, [request, onExpired, query]);

  useEffect(() => {
    if (request || failed || !next || !end.current) return;
    const observer = new IntersectionObserver(
      ([entry]) => {
        if (entry.isIntersecting) setRequest({ cursor: next });
      },
      { root: pane.current, rootMargin: "0px 0px 120px" },
    );
    observer.observe(end.current);
    return () => observer.disconnect();
  }, [request, failed, next]);

  function retry() {
    setFailed(false);
    setRequest({ cursor: next });
  }
  return { items, pane, end, request, failed, retry };
}
