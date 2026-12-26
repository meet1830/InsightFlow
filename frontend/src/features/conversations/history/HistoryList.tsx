import { Button } from "@/components/ui/button";
import historyStyles from "@/features/conversations/history/ConversationHistory.module.css";
import {
  historyLabels,
  type HistoryProps,
} from "@/features/conversations/history/history.types";
import { useConversationHistory } from "@/features/conversations/history/useConversationHistory";

export function HistoryList({
  query,
  onExpired,
  onOpen,
  selected,
  disabled,
}: Omit<HistoryProps, "revision"> & { query: string }) {
  const { items, pane, end, request, failed, retry } = useConversationHistory(
    query,
    onExpired,
  );
  return (
    <section
      ref={pane}
      aria-label="Private history"
      className={historyStyles.recent}
    >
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
                (item.state || historyLabels[item.type]) +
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
      {!request && failed && <Button onClick={retry}>Retry history</Button>}
    </section>
  );
}
