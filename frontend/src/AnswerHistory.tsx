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
    <section aria-label="Private history" className="recent">
      <ul>
        {items.map((item) => (
          <li key={item.id}>
            <button
              aria-current={selected === item.id}
              disabled={disabled}
              onClick={() => onOpen(item.id)}
              title={
                item.question +
                " · " +
                (item.state || labels[item.type]) +
                " · " +
                (item.savedAt
                  ? new Date(item.savedAt).toLocaleString()
                  : "Time unavailable")
              }
              className="nav-row"
            >
              <span className="truncate">{item.question}</span>
              {item.state &&
                ["RUNNING", "QUEUED", "CANCELLING"].includes(item.state) && (
                  <span
                    className="ml-auto animate-pulse text-primary"
                    aria-label={item.state}
                  >
                    ●
                  </span>
                )}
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
