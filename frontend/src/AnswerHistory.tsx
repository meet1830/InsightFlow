import { useEffect, useState } from "react";
import { Button } from "@/components/ui/button";

const labels = {
  TABLE: "Table",
  EXPLANATION: "Explanation",
  DEFINITION: "Definition",
  FAILED: "Failed",
  UNCONFIRMED: "Unconfirmed",
  CLARIFICATION: "Needs clarification",
};
type Summary = {
  id: string;
  question: string;
  type: keyof typeof labels;
  state?: string | null;
  savedAt: string | null;
};

export function AnswerHistory({
  onExpired,
  onOpen,
  selected,
  disabled,
}: {
  onExpired: () => void;
  onOpen: React.Dispatch<string>;
  selected?: string;
  disabled: boolean;
}) {
  const [items, setItems] = useState<Summary[]>([]);
  const [next, setNext] = useState<string | null>(null);
  const [request, setRequest] = useState<{ cursor: string | null } | null>({
    cursor: null,
  });
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    if (!request) return;
    const controller = new AbortController();
    const { signal } = controller;
    const suffix = request.cursor
      ? "?cursor=" + encodeURIComponent(request.cursor)
      : "";
    async function load() {
      try {
        const response = await fetch("/api/v1/questions" + suffix, {
          cache: "no-store",
          signal,
        });
        if (signal.aborted) return;
        if (response.status === 401 || response.status === 403) {
          onExpired();
          return;
        }
        if (!response.ok) throw new Error();
        const page = await response.json();
        if (signal.aborted) return;
        if (
          !Array.isArray(page.items) ||
          !page.items.every(
            (item: Summary) =>
              typeof item?.id === "string" &&
              typeof item.question === "string" &&
              Object.hasOwn(labels, item.type) &&
              (item.savedAt == null || typeof item.savedAt === "string"),
          ) ||
          (page.nextCursor != null && typeof page.nextCursor !== "string")
        )
          throw new Error();
        setItems((previous) =>
          Array.from(
            new Map(
              [...previous, ...page.items].map((item) => [item.id, item]),
            ).values(),
          ),
        );
        setNext(page.nextCursor);
      } catch {
        if (!signal.aborted) setFailed(true);
      } finally {
        if (!signal.aborted) setRequest(null);
      }
    }
    void load();
    return () => controller.abort();
  }, [request, onExpired]);

  return (
    <section aria-label="Private history" className="space-y-3">
      <ul className="max-h-52 md:max-h-[60vh] divide-y divide-slate-200 overflow-auto">
        {items.map((item) => (
          <li key={item.id}>
            <button
              aria-current={selected === item.id}
              disabled={disabled}
              onClick={() => onOpen(item.id)}
              className="aria-current:bg-blue-50 w-full cursor-pointer rounded-lg px-3 py-2 text-left hover:bg-slate-50 disabled:opacity-60"
            >
              <span className="block break-words font-medium text-primary">
                {item.question}
              </span>
              <span className="text-xs text-slate-600">
                {item.state &&
                [
                  "QUEUED",
                  "RUNNING",
                  "CANCELLING",
                  "CANCELLED",
                  "TIMED_OUT",
                  "INTERRUPTED",
                ].includes(item.state)
                  ? item.state.toLowerCase().replace("_", " ")
                  : labels[item.type]}{" "}
                ·{" "}
                {item.savedAt
                  ? new Date(item.savedAt).toLocaleString()
                  : "Time unavailable"}
              </span>
            </button>
          </li>
        ))}
      </ul>
      {request ? (
        <p role="status">Loading history…</p>
      ) : failed ? (
        <p role="alert">Could not load history.</p>
      ) : (
        !items.length && <p>No conversations yet.</p>
      )}
      {!request && (failed || next) && (
        <Button
          onClick={() => {
            setFailed(false);
            setRequest({ cursor: next });
          }}
        >
          {failed ? "Retry history" : "Load older"}
        </Button>
      )}
    </section>
  );
}
