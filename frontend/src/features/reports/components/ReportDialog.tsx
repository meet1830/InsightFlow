import { Button } from "@/components/ui/button";
import { useReportDownload } from "@/features/reports/hooks/useReportDownload";
import {
  eligible,
  reportLabels,
  reportSections,
  type ReportProps,
} from "@/features/reports/report.types";

export function ReportDialog(props: ReportProps & { close: () => void }) {
  const { view } = props;
  const {
    dialog,
    cancel,
    busy,
    mode,
    choose,
    items,
    chosen,
    setChosen,
    included,
    setIncluded,
    error,
    download,
  } = useReportDownload(props);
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
                onChange={() => choose(option)}
              />{" "}
              {option}
            </label>
          ),
        )}
        {mode !== "Current response" && (
          <p>Only responses on the visible branch are included.</p>
        )}
        {mode !== "Current response" && (
          <div className="max-h-48 space-y-2 overflow-auto rounded-lg bg-slate-50 p-3">
            {items.map((item) => (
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
            {reportSections.map((section) => (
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
                {reportLabels[section]}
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
