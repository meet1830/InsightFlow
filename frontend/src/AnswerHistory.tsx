import { apiFetch } from "./connectivity";
import { useEffect, useState, useRef } from "react";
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
  matchVersion?: number;
  question: string;
  type: keyof typeof labels;
  state?: string | null;
  savedAt: string | null;
};

type Props = {
  onExpired: () => void;
  onOpen: React.Dispatch<Summary>;
  selected?: string;
  disabled: boolean;
  revision: number;
};

export function AnswerHistory({ revision, ...props }: Props) {
  const [input, setInput] = useState("");
  const [query, setQuery] = useState("");
  useEffect(() => {
    const timer = setTimeout(() => setQuery(input.trim()), 300);
    return () => clearTimeout(timer);
  }, [input]);
  return (
    <>
      <input
        className="history-search"
        type="search"
        aria-label="Search conversations"
        placeholder="Search conversations"
        value={input}
        onChange={(event) => setInput(event.target.value)}
      />
      {input.trim() === query ? (
        <HistoryList key={revision + ":" + query} query={query} {...props} />
      ) : (
        <p role="status">Searching…</p>
      )}
    </>
  );
}

function HistoryList({
  query,
  onExpired,
  onOpen,
  selected,
  disabled,
}: Omit<Props, "revision"> & { query: string }) {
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
    const controller = new AbortController();
    const { signal } = controller;
    const params = new URLSearchParams();
    if (query) params.set("q", query);
    if (request.cursor) params.set("cursor", request.cursor);
    const suffix = params.size ? "?" + params : "";
    async function load() {
      try {
        const response = await apiFetch("/api/v1/questions" + suffix, {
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
              (query === "" ||
                (Number.isSafeInteger(item.matchVersion) &&
                  Number(item.matchVersion) > 0)) &&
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

  return (
    <section ref={pane} aria-label="Private history" className="recent">
      <ul>
        {items.map((item) => (
          <li key={item.id}>
            <button
              aria-current={selected === item.id}
              disabled={disabled}
              onClick={() => onOpen(item)}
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
        !items.length && (
          <p>
            {query ? "No matching conversations." : "No conversations yet."}
          </p>
        )
      )}
      <div ref={end} aria-hidden="true" />
      {!request && failed && (
        <Button
          onClick={() => {
            setFailed(false);
            setRequest({ cursor: next });
          }}
        >
          Retry history
        </Button>
      )}
    </section>
  );
}
