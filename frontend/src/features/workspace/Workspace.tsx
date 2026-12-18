import { useState } from "react";
import {
  QueryClient,
  QueryClientProvider,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";
import { ArrowUpRight, History, Square } from "lucide-react";
import { get, isRecord, ApiError } from "@/lib/api";
import { Button } from "@/components/ui/button";
import { post, useAnalysis } from "./analysis";
import { Definition, Result, Rows } from "./Result";

type Conversation = { id: string; title: string };
function conversation(value: unknown): Conversation {
  if (
    !isRecord(value) ||
    typeof value.id !== "string" ||
    !/^\d+$/.test(value.id) ||
    typeof value.title !== "string"
  )
    throw new Error("Invalid conversation");
  return { id: value.id, title: value.title };
}
type Props = { selected?: string; csrf: string };
export function Workspace(props: Props) {
  const [client] = useState(
    () =>
      new QueryClient({
        defaultOptions: {
          queries: { retry: false, refetchOnWindowFocus: false },
        },
      }),
  );
  return (
    <QueryClientProvider client={client}>
      <Desk {...props} />
    </QueryClientProvider>
  );
}

const examples = [
  "What was monthly net revenue in Maharashtra for the last six completed months?",
  "Which five categories had the highest return rate in Maharashtra for the last six completed months?",
];
function Desk({ selected, csrf }: Props) {
  const [id, setId] = useState(selected);
  const [draft, setDraft] = useState("");
  const cache = useQueryClient();
  const current = useQuery({
    queryKey: ["conversation", id],
    enabled: !!id,
    queryFn: async () => conversation(await get("conversations/" + id)),
  });
  const history = useQuery({
    queryKey: ["history"],
    enabled: !id || current.isSuccess,
    queryFn: async () => {
      const data = await get("conversations");
      if (!Array.isArray(data)) throw new Error("Invalid list");
      return data.map(conversation);
    },
  });
  const submit = useMutation({
    mutationFn: (question: string) => post("", csrf, question),
    onSuccess: (data, question) => {
      const key = data.conversationId;
      cache.setQueryData(["analysis", key], data);
      cache.setQueryData(["conversation", key], { id: key, title: question });
      void cache.invalidateQueries({ queryKey: ["history"] });
      setId(key);
      setDraft("");
      window.history.replaceState(null, "", "/workspace/" + key);
    },
  });
  if (current.isError || (!id && history.isError))
    return current.error instanceof ApiError && current.error.status === 404
      ? "Conversation not found."
      : "Unable to open this page.";
  return (
    <div className="grid gap-6 border-t border-slate-200 pt-6 md:grid-cols-[14rem_minmax(0,1fr)]">
      <aside className="order-last md:order-first">
        <h2 className="mb-4 flex items-center gap-2 font-semibold">
          <History size={17} />
          History
        </h2>
        <div className="max-h-96 space-y-1 overflow-auto text-sm md:max-h-[70vh]">
          {history.isError && "History unavailable."}
          {history.data?.length === 0 && "No conversations yet."}
          {history.data?.map((item) => (
            <a
              key={item.id}
              className="line-clamp-2 break-words rounded-lg p-3 hover:bg-slate-50 aria-current:bg-teal-50 aria-current:text-teal-900"
              aria-current={item.id === id ? "page" : undefined}
              href={"/workspace/" + item.id}
            >
              {item.title}
            </a>
          ))}
        </div>
      </aside>
      <section className="min-w-0 space-y-5">
        <h1 className="text-2xl font-semibold tracking-tight">
          Analytics workspace
        </h1>
        <form
          className="rounded-xl border border-slate-300 p-3 focus-within:border-teal-700"
          onSubmit={(event) => {
            event.preventDefault();
            if (draft.trim() && !submit.isPending) submit.mutate(draft.trim());
          }}
        >
          <textarea
            aria-label="Question"
            value={draft}
            onChange={(event) => setDraft(event.target.value)}
            className="w-full resize-y p-1 outline-none"
            maxLength={4000}
            placeholder="Ask about net revenue or category return rates…"
          />
          <div className="flex items-center justify-between gap-2">
            <span className="text-xs text-slate-500">
              Each question starts a new analysis.
            </span>
            <Button disabled={!draft.trim() || submit.isPending}>
              Analyze <ArrowUpRight size={16} />
            </Button>
          </div>
        </form>
        {submit.isError && (
          <p role="alert">Could not submit. Check history before retrying.</p>
        )}
        {!id && (
          <div className="space-y-3">
            <h2 className="font-medium">Try a question</h2>
            {examples.map((q) => (
              <button
                key={q}
                className="block w-full cursor-pointer rounded-xl bg-slate-50 p-4 text-left text-sm hover:bg-teal-50"
                onClick={() => setDraft(q)}
              >
                {q}
              </button>
            ))}
          </div>
        )}
        {id && current.data && (
          <>
            <h2 className="break-words text-lg font-semibold">
              {current.data.title}
            </h2>
            <Progress key={id} id={id} csrf={csrf} />
          </>
        )}
      </section>
    </div>
  );
}

function Progress({ id, csrf }: { id: string; csrf: string }) {
  const cache = useQueryClient();
  const { data, error } = useAnalysis(id);
  const stop = useMutation({
    mutationFn: () => post("/" + id + "/cancel", csrf),
    onSuccess: (value) => cache.setQueryData(["analysis", id], value),
  });
  if (error)
    return (
      <p role="alert">
        Analysis unavailable.{" "}
        <a className="underline" href={"/workspace/" + id}>
          Retry
        </a>
      </p>
    );
  if (!data) return <p>Loading analysis…</p>;
  const { stage, active, details, received } = data;
  return (
    <>
      <div
        className="flex items-center justify-between rounded-xl bg-slate-50 p-4"
        role="status"
      >
        <div>
          <p className="text-xs font-bold tracking-widest text-teal-800">
            {stage}
          </p>
          {details.message && <p>{details.message}</p>}
          {active && received > 0 && <p>{received} provisional rows</p>}
          {stage === "EMPTY" && <p>No matching rows for this period.</p>}
        </div>
        {active && (
          <Button disabled={stop.isPending} onClick={() => stop.mutate()}>
            <Square size={14} />
            Stop
          </Button>
        )}
      </div>
      {stop.isError && active && (
        <p role="alert">Could not stop. Please retry.</p>
      )}
      {active && details.preview && <Rows rows={details.preview} />}
      <dl className="flex flex-wrap gap-3 text-xs">
        {details.applied?.map((item) => (
          <div
            key={item.parameter}
            className="rounded-md border border-slate-200 p-2"
          >
            <dt className="text-slate-500">
              {item.parameter} · {item.origin.toLowerCase()}
            </dt>
            <dd className="font-medium">{item.value}</dd>
          </div>
        ))}
      </dl>
      {stage === "DEFINITION" && details.citation && (
        <Definition citation={details.citation} />
      )}
      {!active && details.answer && (
        <Result
          id={id}
          answer={details.answer}
          citation={details.citation}
          chart={details.chart}
        />
      )}
    </>
  );
}
