import {
  readVersion,
  selectedChartKind,
  type Chart,
  type Kind,
  type Version,
} from "@/features/conversations/reporting";
import {
  eligible,
  reportSections,
  type ReportProps,
} from "@/features/reports/report.types";
import { useEffect, useRef, useState } from "react";

export function useReportDownload({
  view,
  items: visible,
  onExpired,
  close,
}: ReportProps & { close: () => void }) {
  const [items] = useState(visible);
  const dialog = useRef<HTMLDialogElement>(null);
  const [mode, setMode] = useState("Current response");
  const [chosen, setChosen] = useState<number[]>(
    eligible(view) ? [view.version] : [],
  );
  const [included, setIncluded] = useState(reportSections);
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
  function choose(next: string) {
    setError("");
    setMode(next);
    setChosen(
      next === "Entire conversation"
        ? items.filter(eligible).map((item) => item.version)
        : eligible(view)
          ? [view.version]
          : [],
    );
  }
  async function download() {
    setError("");
    setBusy(true);
    try {
      const answers: Version[] = [];
      const choices = new Map<Chart, Kind>();
      for (const version of [...chosen].sort((a, b) => a - b)) {
        const item = await readVersion(
          view.id,
          version,
          request.current?.signal,
          onExpired,
        );
        const originalView = items.find(
          (candidate) => candidate.version === version,
        );
        if (!eligible(item)) throw new Error();
        if (originalView?.type === "TABLE" && item.type === "TABLE") {
          const source = [
            originalView,
            ...(originalView.investigation?.following ?? []),
          ];
          [item, ...(item.investigation?.following ?? [])].forEach(
            (table, i) => {
              const original = source[i]?.chart;
              const kind = original && selectedChartKind(original);
              if (kind && table.chart?.types.includes(kind))
                choices.set(table.chart, kind);
            },
          );
        }
        answers.push(item);
      }
      const { generateReport } =
        await import("@/features/reports/pdf/generateReport");
      const blob = await generateReport(
        answers,
        included,
        request.current?.signal,
        choices,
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
  return {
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
  };
}
