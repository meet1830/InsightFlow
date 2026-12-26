import historyStyles from "@/features/conversations/history/ConversationHistory.module.css";
import type { HistoryProps } from "@/features/conversations/history/history.types";
import { HistoryList } from "@/features/conversations/history/HistoryList";
import { RotateCcw } from "lucide-react";
import { useEffect, useState } from "react";

export function ConversationHistory({
  revision,
  onRefresh,
  ...props
}: HistoryProps & { onRefresh: () => void }) {
  const [input, setInput] = useState("");
  const [query, setQuery] = useState("");
  useEffect(() => {
    const timer = setTimeout(() => setQuery(input.trim()), 300);
    return () => clearTimeout(timer);
  }, [input]);
  return (
    <>
      <div className={historyStyles.recentLabel}>
        Recent
        <button
          aria-label="Refresh history"
          className="icon-action"
          onClick={onRefresh}
        >
          <RotateCcw size={14} />
        </button>
      </div>
      <input
        className={historyStyles.historySearch}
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
