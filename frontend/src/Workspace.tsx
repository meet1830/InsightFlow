import { AnswerHistory } from "./AnswerHistory";
import { useEffect, useRef, useState } from "react";
import { Button } from "@/components/ui/button";

const endpoint = "/api/v1/questions";
const pageSize = 50;
type Definition = { id: string; term: string; definition: string };
type Answer = { id: string; question: string; definitions: Definition[] } & (
  { type: "DEFINITION" } | TableResult
);
type TableResult = {
  type: "TABLE";
  columns: { label: string; postgresType: string }[];
  rows: (string | null)[][];
  truncated: boolean;
  sql: string;
  parameters: { type: string; value: string }[];
  assumptions: string[];
};

function Results({ answer }: { answer: Answer }) {
  const [page, setPage] = useState(0);
  const glossary = answer.definitions.length > 0 && (
    <div className="rounded-lg bg-slate-50 p-4">
      <h4 className="text-sm font-semibold text-slate-600">Shared glossary</h4>
      <dl className="break-words">
        {answer.definitions.map(({ id, term, definition }) => (
          <div key={id} className="mt-3">
            <dt className="font-semibold">{term}</dt>
            <dd className="whitespace-pre-wrap">{definition}</dd>
          </div>
        ))}
      </dl>
    </div>
  );
  if (answer.type === "DEFINITION")
    return (
      <section className="space-y-4 border-t border-slate-200 pt-5">
        <h3 className="break-words font-semibold">{answer.question}</h3>
        {glossary}
      </section>
    );
  const start = page * pageSize;
  const count = answer.rows.length;
  return (
    <section className="space-y-4 border-t border-slate-200 pt-5">
      <h3 className="break-words font-semibold">{answer.question}</h3>
      {glossary}
      {answer.truncated && (
        <p className="rounded-lg bg-amber-50 p-3 text-amber-900">
          Partial results · Only the first 10,000 rows are shown. Totals from
          this preview may be incomplete.
        </p>
      )}
      <p className="text-sm text-slate-600">
        {count ? count.toLocaleString() + " rows returned" : "No matching rows"}{" "}
        · 10,000 row limit · 30 second SQL timeout
      </p>
      <div className="overflow-auto rounded-lg border border-slate-200">
        <table
          className="w-full text-left text-sm tabular-nums"
          aria-label="Query results"
        >
          <thead className="bg-slate-100">
            <tr>
              {answer.columns.map((column, i) => (
                <th key={i} scope="col" className="px-4 py-3">
                  {column.label}
                  <span className="block text-xs font-normal text-slate-500">
                    {column.postgresType}
                  </span>
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {answer.rows.slice(start, start + pageSize).map((row, i) => (
              <tr key={i} className="border-t border-slate-100">
                {row.map((cell, j) => (
                  <td
                    key={j}
                    className="max-w-sm px-4 py-2 whitespace-pre-wrap break-words"
                  >
                    {cell === null ? (
                      <em className="text-slate-500">NULL</em>
                    ) : cell === "" ? (
                      <em className="text-slate-500">Empty text</em>
                    ) : (
                      cell
                    )}
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {count > pageSize && (
        <div className="flex items-center justify-between text-sm">
          <Button disabled={!page} onClick={() => setPage(page - 1)}>
            Previous
          </Button>
          {start + 1}–{Math.min(count, start + pageSize)} of {count}
          <Button
            disabled={start + pageSize >= count}
            onClick={() => setPage(page + 1)}
          >
            Next
          </Button>
        </div>
      )}
      <details className="space-y-3">
        <summary className="cursor-pointer font-medium text-primary">
          SQL, dates and filters
        </summary>
        <pre className="overflow-auto rounded-lg bg-slate-900 p-4 text-sm whitespace-pre-wrap break-all text-white">
          {answer.sql}
        </pre>
        <p>Bound values in placeholder order</p>
        {answer.parameters.length === 0 && <p>None</p>}
        <ol className="list-inside list-decimal">
          {answer.parameters.map((binding, i) => (
            <li key={i} className="break-all">
              {binding.type} · <code>{JSON.stringify(binding.value)}</code>
            </li>
          ))}
        </ol>
      </details>
      <details>
        <summary className="cursor-pointer font-medium text-primary">
          Model assumptions
        </summary>
        {answer.assumptions.length ? (
          <ul className="list-inside list-disc">
            {answer.assumptions.map((text, i) => (
              <li key={i} className="break-words">
                {text}
              </li>
            ))}
          </ul>
        ) : (
          <p>None stated</p>
        )}
      </details>
    </section>
  );
}

export function Workspace({
  csrfToken,
  onExpired,
}: {
  csrfToken: string;
  onExpired: () => void;
}) {
  const [showHistory, setShowHistory] = useState(false);
  const [revision, setRevision] = useState(0);
  const [question, setQuestion] = useState("");
  const [answer, setAnswer] = useState<Answer>();
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const [clarification, setClarification] = useState("");
  const active = useRef<AbortController | null>(null);

  useEffect(() => {
    const id = new URLSearchParams(location.search).get("answer");
    if (id) {
      const controller = new AbortController();
      active.current = controller;
      void request(
        controller,
        endpoint + "/" + encodeURIComponent(id),
        {},
        onExpired,
      );
    }
    return () => active.current?.abort();
  }, [onExpired]);

  async function request(
    controller: AbortController,
    url: string,
    options: RequestInit,
    expire: () => void,
  ) {
    const { signal } = controller;
    setPending(true);
    setAnswer(undefined);
    setError("");
    setClarification("");
    try {
      const response = await fetch(url, {
        ...options,
        cache: "no-store",
        signal,
      });
      if (signal.aborted) return;
      if (response.status === 401 || response.status === 403) {
        expire();
        return;
      }
      const data = await response.json();
      if (signal.aborted) return;
      if (!response.ok) {
        setError(
          response.status === 404
            ? "This answer is unavailable."
            : (typeof data.detail === "string"
                ? data.detail
                : "Request failed.") +
                (data.requestId ? " Request ID " + data.requestId : ""),
        );
        return;
      }
      if (typeof data.clarification === "string") {
        setClarification(data.clarification);
        return;
      }
      if (
        typeof data.id !== "string" ||
        typeof data.question !== "string" ||
        !Array.isArray(data.definitions) ||
        !data.definitions.every(
          (entry: Definition) =>
            typeof entry?.id === "string" &&
            typeof entry.term === "string" &&
            typeof entry.definition === "string",
        ) ||
        (data.type === "DEFINITION"
          ? data.definitions.length === 0
          : data.type !== "TABLE" ||
            typeof data.sql !== "string" ||
            !Array.isArray(data.columns) ||
            !Array.isArray(data.rows) ||
            !Array.isArray(data.parameters) ||
            !Array.isArray(data.assumptions) ||
            typeof data.truncated !== "boolean")
      )
        throw new Error();
      if (options.method === "POST") setRevision((value) => value + 1);
      setAnswer(data);
      setQuestion(data.question);
      history.replaceState(null, "", "/?answer=" + encodeURIComponent(data.id));
    } catch {
      if (!signal.aborted) setError("Could not load the answer. Try again.");
    } finally {
      if (!signal.aborted) {
        setPending(false);
        active.current = null;
      }
    }
  }

  return (
    <section className="space-y-5 rounded-2xl border border-slate-200 bg-white p-5 shadow-sm sm:p-7">
      <Button
        aria-expanded={showHistory}
        onClick={() => setShowHistory(!showHistory)}
      >
        Private history
      </Button>
      {showHistory && (
        <AnswerHistory
          key={revision}
          disabled={pending}
          onExpired={onExpired}
          onOpen={(id) => {
            if (active.current) return;
            const controller = new AbortController();
            active.current = controller;
            history.replaceState(
              null,
              "",
              "/?answer=" + encodeURIComponent(id),
            );
            void request(
              controller,
              endpoint + "/" + encodeURIComponent(id),
              {},
              onExpired,
            );
          }}
        />
      )}
      <form
        className="space-y-3"
        onSubmit={(event) => {
          event.preventDefault();
          if (active.current || !question.trim()) return;
          history.replaceState(null, "", "/");
          const controller = new AbortController();
          active.current = controller;
          void request(
            controller,
            endpoint,
            {
              method: "POST",
              headers: {
                "Content-Type": "application/json",
                "X-CSRF-TOKEN": csrfToken,
              },
              body: JSON.stringify({ question: question.trim() }),
            },
            onExpired,
          );
        }}
      >
        <label htmlFor="question" className="block text-xl font-semibold">
          Ask a question
        </label>
        <textarea
          id="question"
          className="w-full rounded-lg border border-slate-300 p-3 focus:outline-primary"
          rows={3}
          placeholder="Show the latest five orders"
          value={question}
          disabled={pending}
          onChange={(event) => setQuestion(event.target.value)}
        />
        <div className="flex flex-wrap items-center justify-between gap-3">
          <p className="text-sm text-slate-600">
            Use synthetic data only. Successful answers are saved in your
            private history.
          </p>
          <Button disabled={pending || !question.trim()}>Ask</Button>
        </div>
      </form>
      {pending && <p role="status">Loading answer…</p>}
      {error && (
        <p role="alert" className="text-red-700">
          {error}
        </p>
      )}
      {clarification && (
        <p role="status" className="break-words">
          {clarification} Edit your question and ask again.
        </p>
      )}
      {answer && <Results key={answer.id} answer={answer} />}
    </section>
  );
}
