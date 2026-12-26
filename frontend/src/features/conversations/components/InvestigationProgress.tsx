import { Button } from "@/components/ui/button";
import { useInvestigation } from "@/features/conversations/hooks/useInvestigation";
import type { Progress } from "@/features/conversations/model/answer.types";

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

export function InvestigationProgress({
  path,
  initial,
  onRefresh,
  onCancel,
}: {
  path: string;
  initial: Progress;
  onRefresh: () => void;
  onCancel: () => void;
}) {
  const { progress, offline } = useInvestigation(path, initial, onRefresh);
  const [stage, number] = (progress.stage ?? progress.state).split("_");
  return (
    <div className="flex flex-wrap items-center gap-3 rounded-lg bg-slate-50 p-4">
      <p role="status" className="flex-1">
        {offline
          ? "Reconnecting to your investigation…"
          : `${number ? "Check " + number + " · " : ""}${labels[stage] ?? "Checking progress"}`}
      </p>
      <Button disabled={progress.state === "CANCELLING"} onClick={onCancel}>
        Cancel investigation
      </Button>
    </div>
  );
}
