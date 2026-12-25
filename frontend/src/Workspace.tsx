import { Investigation, type Progress } from "./Investigation";
import { ResultChart, type Chart } from "./ResultChart";
import {
  RotateCcw,
  Pencil,
  Plus,
  ChevronLeft,
  ChevronRight,
} from "lucide-react";
import { AnswerHistory } from "./AnswerHistory";
import { useEffect, useRef, useState } from "react";
import { Button } from "@/components/ui/button";

const endpoint = "/api/v1/questions";
const pageSize = 50;
type Definition = { id: string; term: string; definition: string };
type Answer = { id: string; question: string; definitions: Definition[] } & (
  { type: "DEFINITION" } | TableResult
);
type Decision = "USE_ONCE" | "ADD" | "REPLACE";
type Proposal = {
  term: string;
  definition: string;
  previous?: Definition | null;
};
type Citation = {
  check: number;
  row: number;
  column: number;
  value: string;
  period?: string | null;
};
type Findings = {
  measured: {
    label: string;
    current: Citation;
    earlier?: Citation | null;
    direction?: "rose" | "fell" | "held steady" | null;
  }[];
  hypothesis?: string | null;
  limitations: string[];
};
const stops = {
  VALIDATION_FAILED: "The query failed validation.",
  EXECUTION_FAILED: "The query could not run.",
  REPAIR_FAILED: "The correction repeated a failed query.",
  FINISH: "Investigation complete",
  REVIEW_FAILED:
    "The model returned an invalid review. The completed checks are available below. Retry to request a new analysis.",
  INSUFFICIENT: "Insufficient evidence to continue.",
  REPEATED: "Stopped because the next query repeated an earlier check.",
  EMPTY: "No matching rows. The investigation stopped without assuming zero.",
  BUDGET: "Check limit reached. The investigation is incomplete.",
  CLARIFICATION: "Reply to confirm the scope or supply missing context.",
};
type TableResult = {
  check?: { purpose: string; dependsOn?: number | null };
  investigation?: {
    stop: keyof typeof stops;
    findings?: Findings | null;
    clarification?: string | null;
    following: (Answer & TableResult)[];
  };
  chart?: Chart;
  proposal?: Proposal;
  glossaryDecision?: Decision | null;
  clarificationPoints?: string[];
  type: "TABLE";
  columns: { label: string; postgresType: string }[];
  rows: (string | null)[][];
  truncated: boolean;
  sql: string;
  parameters: { type: string; value: string }[];
  assumptions: string[];
};

function Learning({
  answer,
  decide,
  latest,
}: {
  latest: boolean;
  answer: TableResult;
  decide: React.Dispatch<Decision>;
}) {
  const offer = answer.proposal;
  if (!offer) return null;
  if (!latest || answer.glossaryDecision)
    return (
      <section className="rounded-lg bg-slate-50 p-4 break-words">
        <h4 className="font-semibold">Rule from this question</h4>
        <p className="whitespace-pre-wrap">
          {offer.term} — {offer.definition}
        </p>
        {answer.glossaryDecision && (
          <p role="status">
            {answer.glossaryDecision === "USE_ONCE"
              ? "Used once. The shared glossary was unchanged."
              : "Saved to the shared glossary."}
          </p>
        )}
      </section>
    );
  return (
    <section className="space-y-3 rounded-lg border border-slate-200 p-4 break-words">
      <h4 className="font-semibold">
        Share this definition with all analysts?
      </h4>
      <p className="whitespace-pre-wrap font-medium">{offer.term}</p>
      {offer.previous && (
        <div>
          <p className="text-sm text-slate-600">Current definition</p>
          <p className="whitespace-pre-wrap">{offer.previous.definition}</p>
        </div>
      )}
      <div>
        <p className="text-sm text-slate-600">
          Proposed definition from your question
        </p>
        <p className="whitespace-pre-wrap">{offer.definition}</p>
      </div>
      <p className="text-sm">
        This answer stays private. Share only reusable rules without sensitive
        details.
      </p>
      <div className="flex flex-wrap gap-2">
        <Button onClick={() => decide("USE_ONCE")}>Use once</Button>
        <Button onClick={() => decide(offer.previous ? "REPLACE" : "ADD")}>
          {offer.previous ? "Confirm replacement" : "Add to glossary"}
        </Button>
      </div>
    </section>
  );
}

function validFindings(answer: TableResult) {
  const findings = answer.investigation?.findings;
  if (findings == null) return true;
  const tables = [answer, ...(answer.investigation?.following ?? [])];
  function matches(cell: Citation, label: string) {
    const table = tables[cell?.check - 1];
    return (
      !!table &&
      !table.truncated &&
      Number.isInteger(cell.check) &&
      Number.isInteger(cell.row) &&
      Number.isInteger(cell.column) &&
      typeof cell.value === "string" &&
      (cell.period == null || typeof cell.period === "string") &&
      table.columns?.[cell.column - 1]?.label === label &&
      table.rows?.[cell.row - 1]?.[cell.column - 1] === cell.value
    );
  }
  return (
    Array.isArray(findings.measured) &&
    findings.measured.every(
      (item) =>
        typeof item?.label === "string" &&
        matches(item.current, item.label) &&
        (item.earlier == null
          ? item.direction == null
          : matches(item.earlier, item.label) &&
            item.earlier.check === item.current.check &&
            item.earlier.column === item.current.column &&
            ["rose", "fell", "held steady"].includes(item.direction ?? "")),
    ) &&
    (findings.hypothesis == null || typeof findings.hypothesis === "string") &&
    Array.isArray(findings.limitations) &&
    findings.limitations.every((text) => typeof text === "string")
  );
}

function CitationLink({ cell }: { cell: Citation }) {
  return (
    <a
      className="font-medium text-blue-800 underline underline-offset-2"
      href={`#cell-${cell.check}-${cell.row}-${cell.column}`}
    >
      {cell.value} {cell.period && `(${cell.period}) `}· Check {cell.check}, row{" "}
      {cell.row}
    </a>
  );
}

function FindingsPanel({ findings }: { findings: Findings }) {
  return (
    <div className="space-y-3 break-words">
      {findings.measured.length > 0 && (
        <section>
          <h3 className="font-semibold">Measured findings</h3>
          <ul className="list-disc space-y-2 pl-5">
            {findings.measured.map(
              ({ label, current, earlier, direction }, index) => (
                <li key={index}>
                  {label}{" "}
                  {earlier ? (
                    <>
                      {direction} from <CitationLink cell={earlier} /> to{" "}
                    </>
                  ) : (
                    "was "
                  )}
                  <CitationLink cell={current} />
                </li>
              ),
            )}
          </ul>
        </section>
      )}
      {findings.hypothesis && (
        <section>
          <h3 className="font-semibold">Hypothesis to test</h3>
          <p>{findings.hypothesis}</p>
        </section>
      )}
      <section>
        <h3 className="font-semibold">Limitations</h3>
        {findings.limitations.map((text) => (
          <p key={text}>{text}</p>
        ))}
      </section>
    </div>
  );
}

function Evidence({ answer }: { answer: Answer }) {
  if (answer.type === "DEFINITION" || !answer.investigation)
    return <Results answer={answer} />;
  const { stop, clarification, following, findings } = answer.investigation;
  return (
    <section className="space-y-5">
      <div role="status" className="rounded-lg bg-slate-50 p-4 break-words">
        {clarification && <p className="font-medium">{clarification}</p>}
        {stop.endsWith("_FAILED") ? (
          <>
            Check {following.length + 2} failed. {stops[stop]} The investigation
            is incomplete. Earlier results cannot confirm the failed check.
          </>
        ) : (
          stops[stop]
        )}
      </div>
      {findings && <FindingsPanel findings={findings} />}
      {[answer, ...following].map((item, index) => (
        <section key={index}>
          <h3 className="font-semibold break-words">
            Check {index + 1} · {item.check?.purpose}
          </h3>
          {item.check?.dependsOn && (
            <p className="text-sm text-slate-600">
              Based on check {item.check.dependsOn}
            </p>
          )}
          <Results answer={item} check={index + 1} />
        </section>
      ))}
    </section>
  );
}

function Results({ answer, check }: { answer: Answer; check?: number }) {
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
  const start = page * pageSize;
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
            {answer.rows.slice(start, start + pageSize).map((row, i) => (
              <tr key={i} className="border-t border-slate-100">
                <th scope="row" className="px-3 py-2 text-slate-500">
                  #{start + i + 1}
                </th>
                {row.map((cell, j) => (
                  <td
                    key={j}
                    id={
                      check
                        ? `cell-${check}-${start + i + 1}-${j + 1}`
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
    </section>
  );
}

type Version = {
  changes?: string[];
  progress?: Progress | null;
  version: number;
  latestVersion: number;
} & (
  | Answer
  | {
      id: string;
      question: string;
      type: "EXPLANATION" | "FAILED" | "UNCONFIRMED" | "CLARIFICATION";
      detail?: string;
      clarification?: string;
    }
);

function validVersion(data: Version): boolean {
  if (
    typeof data?.id !== "string" ||
    (data.changes !== undefined &&
      (!Array.isArray(data.changes) ||
        data.changes.some((item) => typeof item !== "string"))) ||
    typeof data.question !== "string" ||
    !Number.isInteger(data.version) ||
    !Number.isInteger(data.latestVersion) ||
    data.version < 1 ||
    data.latestVersion < data.version
  )
    return false;
  if (data.type === "FAILED" || data.type === "EXPLANATION")
    return typeof data.detail === "string";
  if (data.type === "CLARIFICATION")
    return typeof data.clarification === "string";
  if (data.type === "UNCONFIRMED") return true;
  if (
    !("definitions" in data) ||
    !Array.isArray(data.definitions) ||
    !data.definitions.every(
      (entry) =>
        typeof entry?.id === "string" &&
        typeof entry.term === "string" &&
        typeof entry.definition === "string",
    )
  )
    return false;
  return data.type === "DEFINITION"
    ? data.definitions.length > 0
    : data.type === "TABLE" &&
        (data.investigation === undefined ||
          (typeof data.check?.purpose === "string" &&
            Object.hasOwn(stops, data.investigation?.stop) &&
            (data.investigation.clarification == null ||
              typeof data.investigation.clarification === "string") &&
            Array.isArray(data.investigation.following) &&
            data.investigation.following.length <= 2 &&
            data.investigation.following.every(
              (item) =>
                item?.type === "TABLE" &&
                item.investigation === undefined &&
                typeof item.check?.purpose === "string" &&
                validVersion({
                  ...item,
                  version: data.version,
                  latestVersion: data.latestVersion,
                }),
            ) &&
            validFindings(data))) &&
        typeof data.sql === "string" &&
        Array.isArray(data.columns) &&
        Array.isArray(data.rows) &&
        Array.isArray(data.parameters) &&
        Array.isArray(data.assumptions) &&
        data.assumptions.every((item) => typeof item === "string") &&
        (data.clarificationPoints === undefined ||
          (Array.isArray(data.clarificationPoints) &&
            data.clarificationPoints.every(
              (item) => typeof item === "string",
            ))) &&
        (data.glossaryDecision == null ||
          ["USE_ONCE", "ADD", "REPLACE"].includes(data.glossaryDecision)) &&
        (data.proposal === undefined ||
          (typeof data.proposal?.term === "string" &&
            typeof data.proposal.definition === "string" &&
            (data.proposal.previous == null ||
              typeof data.proposal.previous.definition === "string"))) &&
        typeof data.truncated === "boolean";
}

export function Workspace({
  csrfToken,
  onExpired,
}: {
  csrfToken: string;
  onExpired: () => void;
}) {
  const [revision, setRevision] = useState(0);
  const [question, setQuestion] = useState("");
  const [view, setView] = useState<Version>();
  const [reply, setReply] = useState<string | null>(null);
  const [editing, setEditing] = useState(false);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const [conflict, setConflict] = useState(false);
  const active = useRef<AbortController | null>(null);

  async function request(
    url: string,
    expire: () => void,
    submission?: { body: object; text: string; token: string },
  ) {
    if (active.current) return;
    const controller = new AbortController();
    active.current = controller;
    const { signal } = controller;
    setPending(true);
    setConflict(false);
    setError("");
    try {
      const response = await fetch(url, {
        cache: "no-store",
        signal,
        ...(submission && {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            "X-CSRF-TOKEN": submission.token,
          },
          body: JSON.stringify(submission.body),
        }),
      });
      if (signal.aborted) return;
      if (response.status === 401 || response.status === 403) {
        setView(undefined);
        setEditing(false);
        setQuestion("");
        history.replaceState(null, "", "/");
        expire();
        return;
      }
      let data = await response.json();
      if (signal.aborted) return;
      if (!response.ok) {
        setConflict(response.status === 409);
        if (submission && typeof data.conversationId === "string") {
          data = {
            type: "FAILED",
            id: data.conversationId,
            version: data.version,
            latestVersion: data.version,
            question: submission.text,
            detail: data.detail,
          };
        } else {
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
      }
      if (!validVersion(data)) throw new Error();
      setReply(null);
      setView(data);
      setQuestion(data.question);
      setEditing(false);
      history.replaceState(null, "", "/?answer=" + encodeURIComponent(data.id));
    } catch {
      if (!signal.aborted)
        setError(
          submission
            ? "Could not confirm the result. Check history before trying again."
            : "Could not load the answer. Try again.",
        );
    } finally {
      if (!signal.aborted) {
        if (submission) setRevision((value) => value + 1);
        setPending(false);
        active.current = null;
      }
    }
  }
  useEffect(() => {
    const id = new URLSearchParams(location.search).get("answer");
    if (id) void request(endpoint + "/" + encodeURIComponent(id), onExpired);
    return () => {
      active.current?.abort();
      active.current = null;
    };
  }, [onExpired]);

  function submit(retry: boolean) {
    const text = question.trim();
    if (!text) return;
    if (!view) history.replaceState(null, "", "/");
    const body = view
      ? {
          expectedVersion: view.latestVersion,
          ...(retry && view.version === view.latestVersion
            ? {}
            : { question: text }),
        }
      : { question: text };
    void request(
      view
        ? endpoint + "/" + encodeURIComponent(view.id) + "/versions"
        : endpoint,
      onExpired,
      { body, text, token: csrfToken },
    );
  }
  function open(id: string, version?: number) {
    void request(
      endpoint +
        "/" +
        encodeURIComponent(id) +
        (version ? "?version=" + version : ""),
      onExpired,
    );
  }

  const running = view?.type === "UNCONFIRMED" && view.progress;
  const path = view
    ? endpoint + "/" + encodeURIComponent(view.id) + "/versions/" + view.version
    : "";
  return (
    <section className="grid min-w-0 overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm md:grid-cols-[15rem_minmax(0,1fr)]">
      <aside className="space-y-4 border-b border-slate-200 bg-slate-50 p-4 md:border-r md:border-b-0">
        <Button
          className="w-full"
          disabled={pending}
          onClick={() => {
            setQuestion("");
            setReply(null);
            setView(undefined);
            setEditing(false);
            setError("");
            history.replaceState(null, "", "/");
          }}
        >
          <Plus size={16} /> New conversation
        </Button>
        <div className="flex items-center justify-between">
          <h2 className="text-sm font-semibold text-slate-600">
            Private history
          </h2>
          <button
            aria-label="Refresh history"
            className="cursor-pointer p-2"
            onClick={() => setRevision((value) => value + 1)}
          >
            <RotateCcw size={15} />
          </button>
        </div>
        <AnswerHistory
          key={revision}
          selected={view?.id}
          disabled={pending}
          onExpired={onExpired}
          onOpen={(id) => open(id)}
        />
      </aside>
      <div className="min-w-0 space-y-5 p-5 sm:p-7">
        {error && (
          <p role="alert" className="text-red-700">
            {error}
          </p>
        )}
        {conflict && error && view && (
          <Button onClick={() => open(view.id)}>Open latest version</Button>
        )}
        {pending && <p role="status">Loading answer…</p>}
        {!view || editing ? (
          <form
            className="space-y-4"
            onSubmit={(event) => {
              event.preventDefault();
              submit(false);
            }}
          >
            <label htmlFor="question" className="block text-xl font-semibold">
              {editing ? "Edit question" : "Ask a question"}
            </label>
            <textarea
              id="question"
              className="w-full rounded-lg border border-slate-300 p-3 focus:outline-primary"
              rows={4}
              placeholder="Show the latest five orders"
              value={question}
              disabled={pending}
              onChange={(event) => setQuestion(event.target.value)}
            />
            <p className="text-sm text-slate-600">
              Use synthetic data only. Every submitted question is saved in your
              private history.
            </p>
            <div className="flex gap-2">
              <Button disabled={pending || !question.trim()}>
                {editing ? "Save and run" : "Ask"}
              </Button>
              {view && (
                <Button
                  type="button"
                  disabled={pending}
                  onClick={() => {
                    setEditing(false);
                    setQuestion(view.question);
                    setError("");
                  }}
                >
                  Cancel
                </Button>
              )}
            </div>
          </form>
        ) : (
          !pending && (
            <>
              <div className="flex flex-wrap items-start justify-between gap-3">
                <h3 className="min-w-0 flex-1 basis-48 text-lg font-semibold whitespace-pre-wrap break-words">
                  {view.question}
                </h3>
                {!running && (
                  <div className="flex gap-2">
                    <Button onClick={() => submit(true)}>
                      <RotateCcw size={15} />
                      Retry
                    </Button>
                    <Button onClick={() => setEditing(true)}>
                      <Pencil size={15} />
                      Edit
                    </Button>
                  </div>
                )}
              </div>
              {view.changes && view.changes.length > 0 && (
                <section className="rounded-lg bg-slate-50 p-3 text-sm break-words">
                  <h4 className="font-semibold">What changed</h4>
                  <ul>
                    {view.changes.map((item, i) => (
                      <li key={i}>{item}</li>
                    ))}
                  </ul>
                </section>
              )}
              {view.latestVersion > 1 && (
                <div className="flex items-center gap-2 text-sm">
                  <button
                    aria-label="Previous version"
                    className="cursor-pointer p-1 disabled:opacity-30"
                    disabled={view.version === 1}
                    onClick={() => open(view.id, view.version - 1)}
                  >
                    <ChevronLeft size={18} />
                  </button>
                  {view.version} / {view.latestVersion}
                  <button
                    aria-label="Next version"
                    className="cursor-pointer p-1 disabled:opacity-30"
                    disabled={view.version === view.latestVersion}
                    onClick={() => open(view.id, view.version + 1)}
                  >
                    <ChevronRight size={18} />
                  </button>
                </div>
              )}
              {view.type === "EXPLANATION" && (
                <section className="space-y-2 break-words">
                  <h4 className="font-semibold">
                    Explanation of the saved answer
                  </h4>
                  <p className="whitespace-pre-wrap">{view.detail}</p>
                </section>
              )}
              {view.type === "FAILED" && (
                <p role="alert" className="text-red-700">
                  {view.detail}
                </p>
              )}
              {view.type === "CLARIFICATION" && (
                <p role="status" className="break-words">
                  {view.clarification}
                </p>
              )}
              {running && (
                <Investigation
                  key={path + "-" + revision}
                  initial={running}
                  path={path}
                  refresh={() => {
                    setRevision((value) => value + 1);
                    open(view.id, view.version);
                  }}
                  cancel={() =>
                    void request(path + "/cancel", onExpired, {
                      body: {},
                      text: view.question,
                      token: csrfToken,
                    })
                  }
                />
              )}
              {view.type === "UNCONFIRMED" && !running && (
                <p role="status">
                  Outcome unconfirmed. This request may still be running. Reopen
                  to check for a result.
                </p>
              )}
              {view.type === "TABLE" && (
                <Learning
                  latest={view.version === view.latestVersion}
                  answer={view}
                  decide={(decision) =>
                    void request(
                      endpoint +
                        "/" +
                        encodeURIComponent(view.id) +
                        "/glossary",
                      onExpired,
                      {
                        body: { expectedVersion: view.version, decision },
                        text: view.question,
                        token: csrfToken,
                      },
                    )
                  }
                />
              )}
              {(view.type === "TABLE" || view.type === "DEFINITION") && (
                <Evidence key={view.id + view.version} answer={view} />
              )}
              {view.version === view.latestVersion &&
                [
                  "TABLE",
                  "DEFINITION",
                  "EXPLANATION",
                  "CLARIFICATION",
                ].includes(view.type) &&
                (reply === null ? (
                  <Button onClick={() => setReply("")}>Reply</Button>
                ) : (
                  <form
                    className="space-y-3 border-t pt-4"
                    onSubmit={(event) => {
                      event.preventDefault();
                      const text = reply.trim();
                      if (text)
                        void request(
                          endpoint +
                            "/" +
                            encodeURIComponent(view.id) +
                            "/versions",
                          onExpired,
                          {
                            body: {
                              expectedVersion: view.version,
                              reply: text,
                            },
                            text,
                            token: csrfToken,
                          },
                        );
                    }}
                  >
                    <label htmlFor="reply" className="font-semibold">
                      Reply to this answer
                    </label>
                    <textarea
                      id="reply"
                      rows={3}
                      className="w-full rounded-lg border border-slate-300 p-3"
                      placeholder="Try a different region or ask about row 2"
                      value={reply}
                      onChange={(event) => setReply(event.target.value)}
                    />
                    <div className="flex gap-2">
                      <Button disabled={!reply.trim()}>Send reply</Button>
                      <Button type="button" onClick={() => setReply(null)}>
                        Cancel
                      </Button>
                    </div>
                  </form>
                ))}
            </>
          )
        )}
      </div>
    </section>
  );
}
