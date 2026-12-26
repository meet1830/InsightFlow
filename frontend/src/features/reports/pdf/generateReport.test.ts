// @vitest-environment node
import type { Version } from "@/features/conversations/reporting";
import { autoTable } from "jspdf-autotable";
import { readFileSync } from "node:fs";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { generateReport } from "./generateReport";

vi.mock("jspdf-autotable", { spy: true });
const answer: Version = {
  type: "TABLE",
  version: 1,
  latestVersion: 1,
  question: "Threshold ₹50,000",
  id: "mine",
  definitions: [],
  assumptions: [],
  parameters: [],
  sql: "SELECT amount",
  columns: [{ label: "amount", postgresType: "numeric" }],
  rows: Array.from({ length: 501 }, (_, i) => [String(i + 1) + ".00"]),
  truncated: false,
  check: { purpose: "Revenue" },
  investigation: { stop: "EXECUTION_FAILED", following: [] },
};
beforeEach(() => {
  vi.stubGlobal(
    "fetch",
    async () =>
      new Response(readFileSync("src/assets/fonts/NotoSans-Regular.ttf")),
  );
});
afterEach(() => {
  vi.unstubAllGlobals();
  vi.clearAllMocks();
});
it("renders a PDF Blob with every saved row beyond the workspace page and batch boundary", async () => {
  const blob = await generateReport([answer], ["tables", "question", "sql"]);
  expect(blob?.type).toBe("application/pdf");
  expect(await blob?.slice(0, 5).text()).toBe("%PDF-");
  const rows = vi
    .mocked(autoTable)
    .mock.calls.flatMap(([, opts]) => opts.body!);
  expect(rows).toHaveLength(501);
  expect(rows.at(-1)).toEqual(["#501", "501.00"]);
});
it("rejects a report with no applicable content even when a warning exists", async () => {
  expect(await generateReport([answer], ["charts"])).toBeNull();
  expect(autoTable).not.toHaveBeenCalled();
});
