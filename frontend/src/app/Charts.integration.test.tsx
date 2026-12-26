import { answer, ask, open } from "@/app/testing/conversationFixtures";
import "@testing-library/jest-dom/vitest";
import { cleanup, fireEvent, screen, waitFor } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  history.replaceState(null, "", "/");
});
vi.mock("@/features/conversations/charts/chartRenderer", () => ({
  renderChart: vi.fn(),
}));
const series = {
  ...answer,
  columns: [
    { label: "month", postgresType: "date" },
    { label: "sales_inr", postgresType: "numeric" },
  ],
  rows: [
    ["2026-02-01", "0"],
    ["2026-01-01", "12.30"],
  ],
  chart: {
    dimension: 0,
    measure: 1,
    types: ["LINE", "BAR"],
    reverseLine: true,
  },
};

it("switches charts above the unchanged table and keeps exact values in both orders", async () => {
  const { renderChart } =
    await import("@/features/conversations/charts/chartRenderer");
  const dispose = vi.fn();
  vi.mocked(renderChart).mockReturnValue(dispose);
  const { fetch } = open();
  fetch.mockResolvedValueOnce(Response.json(series));
  ask();
  const table = await screen.findByRole("table");
  expect(screen.getByText("sales inr by month")).toBeVisible();
  expect(screen.getByText(/SQL date parameters/)).toHaveTextContent(
    "2026-11-01T00:00:00+05:30",
  );
  const jan = { label: "2026-01-01", exact: "12.30" },
    feb = { label: "2026-02-01", exact: "0" };
  await waitFor(() =>
    expect(renderChart).toHaveBeenCalledWith(
      expect.anything(),
      "LINE",
      [jan, feb],
      expect.any(Function),
    ),
  );
  fireEvent.click(screen.getByRole("button", { name: "Bar" }));
  await waitFor(() =>
    expect(renderChart).toHaveBeenCalledWith(
      expect.anything(),
      "BAR",
      [feb, jan],
      expect.any(Function),
    ),
  );
  expect(dispose).toHaveBeenCalledOnce();
  expect(screen.getByRole("table")).toBe(table);
  expect(table).toHaveTextContent(/2026-02-01.*2026-01-01.*12.30/);
  expect(fetch).toHaveBeenCalledOnce();
});

it("retains the table and SQL when rendering fails", async () => {
  const { renderChart } =
    await import("@/features/conversations/charts/chartRenderer");
  vi.mocked(renderChart)
    .mockClear()
    .mockImplementationOnce(() => {
      throw new Error("renderer unavailable");
    });
  const { fetch } = open();
  fetch.mockResolvedValueOnce(Response.json(series));
  ask();
  await waitFor(() => expect(renderChart).toHaveBeenCalledOnce());
  expect(screen.queryByRole("figure")).toBeNull();
  expect(screen.getByRole("table")).toBeVisible();
  fireEvent.click(screen.getByText("SQL, dates and filters"));
  expect(
    (await screen.findByText("SELECT")).closest("code")?.textContent,
  ).toContain("SELECT\n    id");
  fireEvent.click(screen.getByText("Show original SQL"));
  expect(screen.getByText(answer.sql)).toBeVisible();
});

it.each([
  { ...series, truncated: true },
  { ...series, chart: { ...series.chart, measure: 99 } },
  { ...series, chart: undefined },
])("skips unavailable charts while preserving saved rows", async (result) => {
  const { fetch } = open();
  fetch.mockResolvedValueOnce(Response.json(result));
  ask();
  expect(await screen.findByText("12.30")).toBeVisible();
  expect(screen.queryByRole("figure")).toBeNull();
});

vi.mock("@/features/reports/pdf/generateReport", () => ({
  generateReport: vi.fn(),
}));

it("passes the selected chart type to PDF generation for the verified response", async () => {
  const { generateReport } =
    await import("@/features/reports/pdf/generateReport");
  vi.mocked(generateReport).mockResolvedValueOnce(null);
  const { fetch } = open();
  fetch
    .mockResolvedValueOnce(Response.json(series))
    .mockResolvedValueOnce(Response.json(series));
  ask();
  fireEvent.click(await screen.findByRole("button", { name: "Bar" }));
  const original = HTMLDialogElement.prototype.showModal;
  const originalClose = HTMLDialogElement.prototype.close;
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  try {
    fireEvent.click(screen.getByRole("button", { name: "Download PDF" }));
    fireEvent.click(await screen.findByRole("button", { name: "Save PDF" }));
    await waitFor(() => expect(generateReport).toHaveBeenCalledOnce());
    const [[saved], , , choices] = vi.mocked(generateReport).mock.calls[0];
    if (saved.type !== "TABLE" || !saved.chart)
      throw new Error("Missing chart");
    expect(choices?.get(saved.chart)).toBe("BAR");
  } finally {
    cleanup();
    HTMLDialogElement.prototype.showModal = original;
    HTMLDialogElement.prototype.close = originalClose;
  }
});
