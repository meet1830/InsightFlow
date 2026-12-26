import { apiFetch } from "./connectivity";
import { lazy, Suspense } from "react";
import { Shell, Welcome } from "./Shell";
import type { Session } from "./Account";
import { loadTimeline, type Turn } from "./timeline";
import { ReportDownload } from "./ReportDownload";
import {
  validVersion,
  stops,
  type Answer,
  type Decision,
  type Citation,
  type TableResult,
  type Findings,
  type Version,
} from "./savedAnswer";
import { Investigation } from "./Investigation";
import { ResultChart } from "./ResultChart";
import {
  RotateCcw,
  Pencil,
  ArrowUp,
  ArrowDown,
  ChevronLeft,
  ChevronRight,
} from "lucide-react";
import { AnswerHistory } from "./AnswerHistory";
import {
  useLayoutEffect,
  useEffectEvent,
  useEffect,
  useRef,
  useState,
} from "react";
import { Button } from "@/components/ui/button";

const endpoint = "/api/v1/questions";
const pageSize = 50;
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

function CitationLink({ cell, version }: { cell: Citation; version: number }) {
  return (
    <a
      className="font-medium text-blue-800 underline underline-offset-2"
      href={`#cell-${version}-${cell.check}-${cell.row}-${cell.column}`}
    >
      {cell.value} {cell.period && `(${cell.period}) `}· Check {cell.check}, row{" "}
      {cell.row}
    </a>
  );
}

function FindingsPanel({
  findings,
  version,
}: {
  findings: Findings;
  version: number;
}) {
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
                      {direction} from{" "}
                      <CitationLink version={version} cell={earlier} /> to{" "}
                    </>
                  ) : (
                    "was "
                  )}
                  <CitationLink version={version} cell={current} />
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

function Evidence({ answer, version }: { answer: Answer; version: number }) {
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
      {findings && <FindingsPanel version={version} findings={findings} />}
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
          <Results version={version} answer={item} check={index + 1} />
        </section>
      ))}
    </section>
  );
}

const SqlBlock = lazy(() => import("./SqlBlock"));

function Results({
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

function Composer({
  initial,
  value,
  change,
  pending,
  send,
}: {
  initial?: boolean;
  value: string;
  change: React.Dispatch<string>;
  pending: boolean;
  send: () => void;
}) {
  return (
    <form
      className="composer"
      onSubmit={(event) => {
        event.preventDefault();
        if (!pending && value.trim()) send();
      }}
    >
      <textarea
        aria-label={initial ? "Ask a question" : "Reply to this answer"}
        placeholder={
          initial
            ? "Ask a question about your data…"
            : "Ask a follow-up question…"
        }
        rows={1}
        value={value}
        disabled={pending}
        onChange={(event) => change(event.target.value)}
        onKeyDown={(event) => {
          if (
            event.key === "Enter" &&
            !event.shiftKey &&
            !event.nativeEvent.isComposing
          ) {
            event.preventDefault();
            event.currentTarget.form?.requestSubmit();
          }
        }}
      />
      <button
        title={initial ? "Ask" : "Send reply"}
        disabled={pending || !value.trim()}
      >
        <ArrowUp size={19} />
        <span className="sr-only">{initial ? "Ask" : "Send reply"}</span>
      </button>
    </form>
  );
}

export function Workspace({
  session,
  health,
  csrfToken,
  onExpired,
}: {
  session?: Session;
  health?: React.ReactNode;
  csrfToken: string;
  onExpired: () => void;
}) {
  const [revision, setRevision] = useState(0);
  const [question, setQuestion] = useState("");
  const [turns, setTurns] = useState<Turn[]>([]);
  const visibleAnswers = turns.map((turn) => turn.answer);
  const view = visibleAnswers.at(-1);
  const [head, setHead] = useState(0);
  const timeline = useRef<HTMLDivElement>(null);
  const [away, setAway] = useState(false);
  const scrollOnOpen = useRef<boolean | number>(false);
  useLayoutEffect(() => {
    if (scrollOnOpen.current) {
      const target = scrollOnOpen.current;
      scrollOnOpen.current = false;
      // Only move the chat viewport. scrollIntoView can move the header as well.
      const pane = timeline.current;
      const last = pane?.querySelector(
        typeof target === "number"
          ? `[data-version="${target}"]`
          : ".turn:last-child",
      );
      if (pane && last) {
        pane.scrollTop +=
          last.getBoundingClientRect().top - pane.getBoundingClientRect().top;
      }
    }
    const el = timeline.current;
    if (!el) return;
    function update() {
      if (el) setAway(el.scrollHeight - el.scrollTop - el.clientHeight > 160);
    }
    update();
    if (typeof ResizeObserver === "undefined") return;
    const observer = new ResizeObserver(update);
    observer.observe(el);
    observer.observe(el.firstElementChild!);
    return () => observer.disconnect();
  }, [turns]);
  function latest() {
    const el = timeline.current;
    if (el) {
      el.scrollTop = el.scrollHeight;
      setAway(false);
    }
  }
  const [reply, setReply] = useState("");
  const [editing, setEditing] = useState<number>();
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const [conflict, setConflict] = useState(false);
  const active = useRef<AbortController | null>(null);

  async function request(
    url: string,
    expire: () => void,
    submission?: { body: object; text: string; token: string },
    previous: Turn[] = [],
    matchVersion?: number,
  ) {
    if (active.current) return;
    const controller = new AbortController();
    active.current = controller;
    const { signal } = controller;
    setPending(true);
    setConflict(false);
    setError("");
    try {
      const response = await apiFetch(url, {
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
        setTurns([]);
        setEditing(undefined);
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
      const next = await loadTimeline(
        endpoint + "/" + encodeURIComponent(data.id),
        data,
        previous,
        signal,
      );
      if (signal.aborted) return;
      setReply("");
      setTurns(next);
      setHead(data.latestVersion);
      scrollOnOpen.current =
        matchVersion ||
        (!!submission && url.endsWith("/versions")) ||
        (!submission && !url.includes("?version="));
      setQuestion(data.question);
      setEditing(undefined);
      history.replaceState(null, "", "/?answer=" + encodeURIComponent(data.id));
    } catch (failure) {
      if (
        !signal.aborted &&
        failure instanceof Response &&
        [401, 403].includes(failure.status)
      ) {
        setTurns([]);
        setEditing(undefined);
        setQuestion("");
        setReply("");
        history.replaceState(null, "", "/");
        expire();
        return;
      }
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
  const restore = useEffectEvent(request);
  useEffect(() => {
    const id = new URLSearchParams(location.search).get("answer");
    if (id) void restore(endpoint + "/" + encodeURIComponent(id), onExpired);
    return () => {
      active.current?.abort();
      active.current = null;
    };
  }, [onExpired]);

  function submit(
    target?: Version,
    action: "edit" | "retry" | "reply" = "edit",
  ) {
    const text =
      action === "retry"
        ? target?.question
        : (action === "reply" ? reply : question).trim();
    if (!text) return;
    const body = {
      ...(target && {
        expectedVersion: head,
        ...(target.version !== head && { baseVersion: target.version }),
      }),
      ...(action === "reply"
        ? { reply: text }
        : action === "edit"
          ? { question: text }
          : {}),
    };
    if (!target) history.replaceState(null, "", "/");
    void request(
      target
        ? endpoint + "/" + encodeURIComponent(target.id) + "/versions"
        : endpoint,
      onExpired,
      { body, text, token: csrfToken },
      turns,
    );
  }
  function open(id: string, version?: number, fromHistory = false) {
    void request(
      endpoint +
        "/" +
        encodeURIComponent(id) +
        (version ? "?version=" + version : ""),
      onExpired,
      undefined,
      version && !fromHistory ? turns : [],
      fromHistory ? version : undefined,
    );
  }
  const busy = view?.type === "UNCONFIRMED" && !!view.progress;

  function editor(target: Version) {
    return (
      <form
        className="space-y-4"
        onSubmit={(event) => {
          event.preventDefault();
          submit(target);
        }}
      >
        <label htmlFor="question" className="block text-xl font-semibold">
          Edit question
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
          <Button disabled={pending || !question.trim()}>Save and run</Button>
          <Button
            type="button"
            disabled={pending}
            onClick={() => {
              setEditing(undefined);
              setQuestion(target.question);
              setError("");
            }}
          >
            Cancel
          </Button>
        </div>
      </form>
    );
  }
  return (
    <Shell
      session={session}
      health={health}
      onExpired={onExpired}
      chat={{
        title: turns[0]?.answer.question,
        pending,
        start: () => {
          setQuestion("");
          setReply("");
          setTurns([]);
          setEditing(undefined);
          setError("");
          setAway(false);
          history.replaceState(null, "", "/");
        },
        history: (show) => (
          <>
            <div className="recent-label">
              Recent
              <button
                aria-label="Refresh history"
                className="icon-action"
                onClick={() => setRevision((value) => value + 1)}
              >
                <RotateCcw size={14} />
              </button>
            </div>
            <AnswerHistory
              revision={revision}
              selected={view?.id}
              disabled={pending}
              onExpired={onExpired}
              onOpen={({ id, matchVersion: version }) => {
                show();
                open(id, version, true);
              }}
            />
          </>
        ),
      }}
    >
      {!view && (
        <Welcome>
          <Composer
            initial
            value={question}
            change={setQuestion}
            pending={pending}
            send={() => submit()}
          />
          <p className="hint">
            Use synthetic data only. Your questions are saved in private
            history.
          </p>
        </Welcome>
      )}
      {view && (
        <div
          className="thread"
          ref={timeline}
          onScroll={(e) => {
            const el = e.currentTarget;
            setAway(el.scrollHeight - el.scrollTop - el.clientHeight > 160);
          }}
        >
          <div className="conversation">
            {turns.map(({ answer: view, siblings }) => {
              const position = siblings.indexOf(view.version);
              const path =
                endpoint +
                "/" +
                encodeURIComponent(view.id) +
                "/versions/" +
                view.version;
              const running = view.type === "UNCONFIRMED" && view.progress;
              return (
                <article
                  data-version={view.version}
                  key={path}
                  className="turn min-w-0 space-y-5"
                >
                  {editing === view.version ? (
                    editor(view)
                  ) : (
                    <div className="question-bubble">
                      <h3 className="font-medium whitespace-pre-wrap break-words">
                        {view.question}
                      </h3>
                      <div className="flex flex-wrap items-center justify-end gap-3 text-sm text-slate-600">
                        {siblings.length > 1 && (
                          <>
                            <button
                              aria-label="Previous version"
                              className="cursor-pointer p-1 disabled:opacity-30"
                              disabled={
                                pending || busy || !!editing || position === 0
                              }
                              onClick={() =>
                                open(view.id, siblings[position - 1])
                              }
                            >
                              <ChevronLeft size={18} />
                            </button>
                            <span>
                              {position + 1} / {siblings.length}
                            </span>
                            <button
                              aria-label="Next version"
                              className="cursor-pointer p-1 disabled:opacity-30"
                              disabled={
                                pending ||
                                busy ||
                                !!editing ||
                                position === siblings.length - 1
                              }
                              onClick={() =>
                                open(view.id, siblings[position + 1])
                              }
                            >
                              <ChevronRight size={18} />
                            </button>
                          </>
                        )}
                        {!busy && (
                          <button
                            disabled={pending || !!editing}
                            title="Edit question"
                            className="icon-action"
                            onClick={() => {
                              setQuestion(view.question);
                              setEditing(view.version);
                            }}
                          >
                            <Pencil size={14} />
                            <span className="sr-only">Edit</span>
                          </button>
                        )}
                      </div>
                    </div>
                  )}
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
                      Outcome unconfirmed. This request may still be running.
                      Reopen to check for a result.
                    </p>
                  )}
                  {view.type === "TABLE" && (
                    <Learning
                      latest={view.version === head}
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
                    <Evidence version={view.version} answer={view} />
                  )}
                  <div className="flex flex-wrap gap-2">
                    {!busy && (
                      <button
                        title="Retry"
                        className="icon-action"
                        disabled={pending || !!editing}
                        onClick={() => submit(view, "retry")}
                      >
                        <RotateCcw size={16} />
                        <span className="sr-only">Retry</span>
                      </button>
                    )}
                    <ReportDownload
                      view={view}
                      items={visibleAnswers}
                      onExpired={onExpired}
                    />
                  </div>
                </article>
              );
            })}
          </div>
        </div>
      )}
      {view && away && (
        <div className="jump">
          <button
            aria-label="Jump to latest"
            title="Jump to latest"
            onClick={latest}
          >
            <ArrowDown size={18} />
          </button>
        </div>
      )}
      <div className="chat-controls">
        {error && (
          <p role="alert" className="text-red-700">
            {error}
          </p>
        )}
        {conflict && error && view && (
          <Button onClick={() => open(view.id)}>Open latest version</Button>
        )}
        {pending && <p role="status">Loading answer…</p>}
        {view &&
          !editing &&
          view.type !== "UNCONFIRMED" &&
          view.type !== "FAILED" && (
            <Composer
              value={reply}
              change={setReply}
              pending={pending}
              send={() => submit(view, "reply")}
            />
          )}
      </div>
    </Shell>
  );
}
