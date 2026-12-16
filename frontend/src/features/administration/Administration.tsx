import { get, isRecord } from "@/lib/api";
import { usePage } from "@/lib/usePage";

async function loadSourceStatus(): Promise<string> {
  const summary = await get("admin/summary");
  if (!isRecord(summary) || typeof summary.sourceStatus !== "string") {
    throw new Error("Invalid administration summary");
  }
  return summary.sourceStatus;
}

export function Administration() {
  const page = usePage(loadSourceStatus);
  if (page.status === "loading") return "Loading…";
  if (page.status === "error") return "Unable to open this page.";
  return (
    <>
      <h1 className="mb-4 text-2xl font-semibold">Administration</h1>
      {page.data}
    </>
  );
}
