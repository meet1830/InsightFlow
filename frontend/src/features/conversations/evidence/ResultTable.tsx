import { Button } from "@/components/ui/button";
import { ResultChart } from "@/features/conversations/charts/ResultChart";
import type { Answer } from "@/features/conversations/model/answer.types";
import { lazy, Suspense, useState } from "react";

const PAGE_SIZE = 50;
const SqlBlock = lazy(() => import("./SqlBlock"));

export function ResultTable({
  answer,
  check,
  version,
}: {
  answer: Answer;
  check?: number;
  version?: number;
}) {
  const [sqlOpen, setSqlOpen] = useState(false);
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
        {glossary}
      </section>
    );
  const start = page * PAGE_SIZE;
  const count = answer.rows.length;
  return (
    <section className="space-y-4 border-t border-slate-200 pt-5">
      {glossary}
      <div className="rounded-lg bg-slate-50 p-4">
        <h4 className="font-medium text-primary">Model assumptions</h4>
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
        {answer.clarificationPoints?.length ? (
          <>
            <h4 className="mt-3 font-medium text-primary">Points to clarify</h4>
            <ul className="list-inside list-disc">
              {answer.clarificationPoints.map((point, i) => (
                <li key={i} className="break-words">
                  {point}
                </li>
              ))}
            </ul>
            <p className="mt-2 text-sm">
              Reply or edit the question to change these assumptions.
            </p>
          </>
        ) : null}
      </div>
      {answer.chart && !answer.truncated && (
        <ResultChart answer={answer} chart={answer.chart} />
      )}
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
              <th scope="col" className="px-3 py-2">
                Row
              </th>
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
            {answer.rows.slice(start, start + PAGE_SIZE).map((row, i) => (
              <tr key={i} className="border-t border-slate-100">
                <th scope="row" className="px-3 py-2 text-slate-500">
                  #{start + i + 1}
                </th>
                {row.map((cell, j) => (
                  <td
                    key={j}
                    id={
                      check
                        ? `cell-${version}-${check}-${start + i + 1}-${j + 1}`
                        : undefined
                    }
                    tabIndex={check ? -1 : undefined}
                    className="max-w-sm scroll-mt-24 px-4 py-2 whitespace-pre-wrap break-words target:bg-amber-100 target:outline-2 target:outline-amber-600"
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
      {count > PAGE_SIZE && (
        <div className="flex items-center justify-between text-sm">
          <Button disabled={!page} onClick={() => setPage(page - 1)}>
            Previous
          </Button>
          {start + 1}–{Math.min(count, start + PAGE_SIZE)} of {count}
          <Button
            disabled={start + PAGE_SIZE >= count}
            onClick={() => setPage(page + 1)}
          >
            Next
          </Button>
        </div>
      )}
      <details
        className="space-y-3"
        onToggle={(event) => setSqlOpen(event.currentTarget.open)}
      >
        <summary className="cursor-pointer font-medium text-primary">
          SQL, dates and filters
        </summary>
        {sqlOpen && (
          <Suspense
            fallback={<pre className="overflow-auto">{answer.sql}</pre>}
          >
            <SqlBlock sql={answer.sql} />
          </Suspense>
        )}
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
    </section>
  );
}
