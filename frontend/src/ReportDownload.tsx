import { useEffect, useRef, useState } from "react";
import { Button } from "@/components/ui/button";
import { validVersion, type Version } from "./savedAnswer";
import { selectedKinds } from "./ResultChart";

const labels = {
  question: "Questions",
  findings: "Findings and explanations",
  definitions: "Definitions",
  assumptions: "Assumptions",
  clarifications: "Clarifications",
  sql: "SQL and parameters",
  tables: "Result tables",
  charts: "Charts",
};
export type Section = keyof typeof labels;
const sections = Object.keys(labels) as Section[];
type Summary = Pick<Version, "version" | "question" | "type">;
function eligible(item: Summary) {
  return item.type !== "FAILED" && item.type !== "UNCONFIRMED";
}
type Props = { view: Version; onExpired: () => void };

export function ReportDownload(props: Props) {
  const [open, setOpen] = useState(false);
  if (!eligible(props.view) && props.view.latestVersion === 1) return null;
  return (
    <>
      <Button type="button" onClick={() => setOpen(true)}>
        Download PDF
      </Button>
      {open && <ReportDialog {...props} close={() => setOpen(false)} />}
    </>
  );
}

function ReportDialog({
  view,
  onExpired,
  close,
}: Props & { close: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [mode, setMode] = useState("Current response");
  const [items, setItems] = useState<Summary[]>();
  const [chosen, setChosen] = useState<number[]>(
    eligible(view) ? [view.version] : [],
  );
  const [included, setIncluded] = useState(sections);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const request = useRef<AbortController | null>(null);
  useEffect(() => {
    const element = dialog.current!;
    request.current = new AbortController();
    element.showModal();
    return () => {
      request.current?.abort();
      element.close();
    };
  }, []);
  function cancel() {
    request.current?.abort();
    close();
  }
  async function read(version: number) {
    const response = await fetch(
      "/api/v1/questions/" +
        encodeURIComponent(view.id) +
        "?version=" +
        version,
      { cache: "no-store", signal: request.current?.signal },
    );
    if (response.status === 401 || response.status === 403) {
      onExpired();
      throw new Error();
    }
    if (!response.ok) throw new Error();
    const item: Version = await response.json();
    if (!validVersion(item) || item.id !== view.id || item.version !== version)
      throw new Error();
    return item;
  }
  async function choose(next: string) {
    setError("");
    setBusy(true);
    try {
      let list = items;
      if (next !== "Current response" && !list) {
        list = [];
        for (let version = 1; version <= view.latestVersion; version++) {
          const { question, type } =
            version === view.version ? view : await read(version);
          list.push({ version, question, type });
        }
        setItems(list);
      }
      setMode(next);
      setChosen(
        next === "Entire conversation"
          ? list!.filter(eligible).map((i) => i.version)
          : eligible(view)
            ? [view.version]
            : [],
      );
    } catch {
      setError(
        "Could not load this conversation. Select the option again to retry.",
      );
    } finally {
      setBusy(false);
    }
  }
  async function download() {
    setError("");
    setBusy(true);
    try {
      const answers: Version[] = [];
      for (const version of [...chosen].sort((a, b) => a - b)) {
        const item = await read(version);
        if (!eligible(item)) throw new Error();
        if (
          item.version === view.version &&
          item.type === "TABLE" &&
          view.type === "TABLE"
        ) {
          const source = [view, ...(view.investigation?.following ?? [])];
          [item, ...(item.investigation?.following ?? [])].forEach(
            (table, i) => {
              const original = source[i]?.chart;
              const kind = original && selectedKinds.get(original);
              if (kind && table.chart?.types.includes(kind))
                selectedKinds.set(table.chart, kind);
            },
          );
        }
        answers.push(item);
      }
      const { generateReport } = await import("./report");
      const blob = await generateReport(
        answers,
        included,
        request.current?.signal,
      );
      if (request.current?.signal.aborted) return;
      if (!blob) {
        setError("Choose sections with content in the selected responses.");
        return;
      }
      const link = document.createElement("a");
      link.download = "InsightFlow-report.pdf";
      link.href = URL.createObjectURL(blob);
      try {
        link.click();
      } finally {
        setTimeout(() => URL.revokeObjectURL(link.href), 30000);
      }
      close();
    } catch {
      setError(
        "Could not create the PDF. Check the selected responses and retry.",
      );
    } finally {
      setBusy(false);
    }
  }
  return (
    <dialog
      ref={dialog}
      aria-label="Download report"
      onCancel={cancel}
      className="m-auto max-h-[90vh] w-[min(32rem,94vw)] rounded-xl p-6 text-slate-800 shadow-xl backdrop:bg-slate-900/40"
    >
      <h2 className="mb-4 text-xl font-semibold">Download report</h2>
      <fieldset disabled={busy} className="space-y-3 text-sm">
        {["Current response", "Entire conversation", "Selected responses"].map(
          (option) => (
            <label key={option} className="block">
              <input
                type="radio"
                name="scope"
                disabled={option === "Current response" && !eligible(view)}
                checked={
                  mode === option &&
                  !(option === "Current response" && !eligible(view))
                }
                onChange={() => void choose(option)}
              />{" "}
              {option}
            </label>
          ),
        )}
        {mode !== "Current response" && (
          <div className="max-h-48 space-y-2 overflow-auto rounded-lg bg-slate-50 p-3">
            {items?.map((item) => (
              <label key={item.version} className="block break-words">
                <input
                  type="checkbox"
                  disabled={!eligible(item) || mode === "Entire conversation"}
                  checked={chosen.includes(item.version)}
                  onChange={(e) =>
                    setChosen(
                      e.target.checked
                        ? [...chosen, item.version]
                        : chosen.filter((n) => n !== item.version),
                    )
                  }
                />{" "}
                {item.version}. {item.question}
                {!eligible(item) && " (unavailable)"}
              </label>
            ))}
          </div>
        )}
        <details>
          <summary className="cursor-pointer font-semibold">
            Customize report content
          </summary>
          <p className="my-2">
            Applies to all selected responses. Relevant warnings stay visible.
          </p>
          <div className="grid grid-cols-2 gap-2">
            {sections.map((section) => (
              <label key={section}>
                <input
                  type="checkbox"
                  checked={included.includes(section)}
                  onChange={(e) =>
                    setIncluded(
                      e.target.checked
                        ? [...included, section]
                        : included.filter((s) => s !== section),
                    )
                  }
                />{" "}
                {labels[section]}
              </label>
            ))}
          </div>
        </details>
      </fieldset>
      {error && (
        <p role="alert" className="mt-3 text-red-700">
          {error}
        </p>
      )}
      <div className="mt-5 flex flex-wrap items-center gap-3">
        <span role="status" className="mr-auto text-sm">
          {busy ? "Preparing…" : chosen.length + " selected"}
        </span>
        <button type="button" onClick={cancel}>
          Cancel
        </button>
        <Button
          disabled={busy || !chosen.length || !included.length}
          onClick={() => void download()}
        >
          Save PDF
        </Button>
      </div>
    </dialog>
  );
}
