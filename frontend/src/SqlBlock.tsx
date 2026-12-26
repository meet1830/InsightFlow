import { useMemo, useState } from "react";
import { format } from "sql-formatter";
import Prism from "prismjs";
import "prismjs/components/prism-sql";

function pretty(sql: string) {
  try {
    const formatted = format(sql, {
      language: "postgresql",
      paramTypes: { positional: true },
      tabWidth: 4,
    });
    // Render tokens as React text, never as HTML from a generated query.
    return Prism.tokenize(formatted, Prism.languages.sql).map((token, i) => {
      if (typeof token === "string") return token;
      const style =
        token.type === "keyword"
          ? "font-bold text-white"
          : token.type === "string"
            ? "text-amber-200"
            : token.type === "comment"
              ? "italic text-neutral-400"
              : "";
      return (
        <span key={i} className={style}>
          {String(token.content)}
        </span>
      );
    });
  } catch {
    return null;
  }
}

export default function SqlBlock({ sql }: { sql: string }) {
  const [original, setOriginal] = useState(false);
  const formatted = useMemo(() => pretty(sql), [sql]);
  return (
    <div>
      {formatted ? (
        <button
          type="button"
          className="text-sm underline mb-2"
          onClick={() => setOriginal(!original)}
        >
          {original ? "Show formatted SQL" : "Show original SQL"}
        </button>
      ) : (
        <p>Showing original SQL. Formatting unavailable.</p>
      )}
      <pre className="overflow-auto rounded-lg bg-neutral-900 p-4 text-sm text-neutral-300">
        <code>{original || !formatted ? sql : formatted}</code>
      </pre>
    </div>
  );
}
