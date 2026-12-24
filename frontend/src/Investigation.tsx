import { useEffect, useEffectEvent, useState } from "react";
import { Button } from "@/components/ui/button";

export type Progress = {
  state: string;
  stage?: string | null;
  revision: number;
};
const labels: Record<string, string> = {
  QUEUED: "Waiting for a worker",
  RUNNING: "Analyzing your question",
  GENERATING: "Preparing the query",
  CORRECTING: "Correcting SQL",
  VALIDATING: "Checking the query",
  EXECUTING: "Running the query",
  REVIEWING: "Choosing the next step",
  SAVING: "Saving evidence",
  CANCELLING: "Stopping the investigation",
};

export function Investigation({
  path,
  initial,
  refresh,
  cancel,
}: {
  path: string;
  initial: Progress;
  refresh: () => void;
  cancel: () => void;
}) {
  const [progress, setProgress] = useState(initial);
  const [offline, setOffline] = useState(false);
  const reload = useEffectEvent(refresh);
  useEffect(() => {
    let closed = false;
    let retry: number;
    let revision = initial.revision;
    const stream = new EventSource(path + "/events");
    function reconnect() {
      if (closed) return;
      stream.close();
      setOffline(true);
      window.clearTimeout(retry);
      retry = window.setTimeout(() => {
        if (!closed) reload();
      }, 1500);
    }
    stream.onerror = reconnect;
    stream.onmessage = (event) => {
      if (closed) return;
      try {
        const next: Progress = JSON.parse(event.data);
        if (
          !Number.isSafeInteger(next.revision) ||
          typeof next.state !== "string"
        )
          throw new Error();
        if (next.revision <= revision) return;
        revision = next.revision;
        if (["QUEUED", "RUNNING", "CANCELLING"].includes(next.state))
          setProgress(next);
        else {
          stream.close();
          reload();
        }
      } catch {
        reconnect();
      }
    };
    return () => {
      closed = true;
      window.clearTimeout(retry);
      stream.close();
    };
  }, [path, initial.revision]);
  const [stage, number] = (progress.stage ?? progress.state).split("_");
  return (
    <div className="flex flex-wrap items-center gap-3 rounded-lg bg-slate-50 p-4">
      <p role="status" className="flex-1">
        {offline
          ? "Reconnecting to your investigation…"
          : `${number ? "Check " + number + " · " : ""}${labels[stage] ?? "Checking progress"}`}
      </p>
      <Button disabled={progress.state === "CANCELLING"} onClick={cancel}>
        Cancel investigation
      </Button>
    </div>
  );
}
