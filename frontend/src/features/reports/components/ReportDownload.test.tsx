import { ReportDownload } from "@/features/reports/components/ReportDownload";
import { generateReport } from "@/features/reports/pdf/generateReport";
import "@testing-library/jest-dom/vitest";
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
} from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";

vi.mock("@/features/reports/pdf/generateReport", () => ({
  generateReport: vi.fn(),
}));
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
  vi.resetAllMocks();
});
const view = {
  type: "CLARIFICATION" as const,
  version: 3,
  latestVersion: 3,
  id: "mine",
  question: "Revenue",
  clarification: "Which year?",
};

function open(includeFailure = true) {
  const expire = vi.fn();
  const fetch = vi.fn(async (url: string) => {
    const version = Number(url.split("=")[1]);
    return Response.json({
      ...view,
      version,
      latestVersion: 4,
      ...(version === 2 ? { type: "FAILED", detail: "Failed" } : {}),
    });
  });
  vi.stubGlobal("fetch", fetch);
  // jsdom does not implement the native dialog methods.
  Object.assign(HTMLDialogElement.prototype, {
    showModal() {
      document.querySelector("dialog")!.open = true;
    },
    close: vi.fn(),
  });
  vi.stubGlobal(
    "URL",
    class extends URL {
      static createObjectURL() {
        return "blob:report";
      }
    },
  );
  const click = vi
    .spyOn(HTMLAnchorElement.prototype, "click")
    .mockImplementation(() => {});
  vi.mocked(generateReport).mockResolvedValue(new Blob(["report"]));
  render(
    <ReportDownload
      view={view}
      items={[
        { ...view, version: 1 },
        ...(includeFailure
          ? [{ ...view, version: 2, type: "FAILED" as const }]
          : []),
        view,
      ]}
      onExpired={expire}
    />,
  );
  fireEvent.click(screen.getByText("Download PDF"));
  return { expire, fetch, click };
}

it("pins the selected versions, skips failures and applies one filter in conversation order", async () => {
  const { fetch, click } = open();
  fireEvent.click(screen.getByLabelText("Selected responses"));
  fireEvent.click(await screen.findByLabelText("1. Revenue"));
  expect(screen.getByLabelText(/2. Revenue/)).toBeDisabled();
  fireEvent.click(screen.getByText("Customize report content"));
  fireEvent.click(screen.getByLabelText("SQL and parameters"));
  fireEvent.click(screen.getByText("Save PDF"));
  await waitFor(() => expect(click).toHaveBeenCalledOnce());
  const [answers, sections] = vi.mocked(generateReport).mock.calls[0];
  expect(answers.map((a) => a.version)).toEqual([1, 3]);
  expect(sections).not.toContain("sql");
  expect(fetch.mock.calls.map(([url]) => url)).toEqual(
    [1, 3].map((v) => "/api/v1/questions/mine?version=" + v),
  );
});
it("rejects the whole conversation if one response is no longer accessible", async () => {
  const { fetch, click } = open();
  fireEvent.click(screen.getByLabelText("Entire conversation"));
  await screen.findByText("2 selected");
  fetch
    .mockResolvedValueOnce(Response.json({ ...view, version: 1 }))
    .mockResolvedValueOnce(new Response(null, { status: 404 }));
  fireEvent.click(screen.getByText("Save PDF"));
  await screen.findByRole("alert");
  expect(generateReport).not.toHaveBeenCalled();
  expect(click).not.toHaveBeenCalled();
});
it.each([401, 403])(
  "expires the session on %i before generating a PDF",
  async (status) => {
    const { fetch, expire } = open();
    fetch.mockResolvedValueOnce(new Response(null, { status }));
    fireEvent.click(screen.getByText("Save PDF"));
    await waitFor(() => expect(expire).toHaveBeenCalledOnce());
    expect(generateReport).not.toHaveBeenCalled();
  },
);
it("keeps the selection after a rendering failure and retries a saved read", async () => {
  const { fetch, click } = open();
  vi.mocked(generateReport).mockRejectedValueOnce(new Error());
  fireEvent.click(screen.getByText("Save PDF"));
  await screen.findByRole("alert");
  expect(click).not.toHaveBeenCalled();
  fireEvent.click(screen.getByText("Save PDF"));
  await waitFor(() => expect(click).toHaveBeenCalledOnce());
  expect(fetch).toHaveBeenCalledTimes(2);
});

it("exports just the visible path even when the conversation has hidden siblings", async () => {
  const { fetch, click } = open(false);
  fireEvent.click(screen.getByLabelText("Entire conversation"));
  expect(screen.queryByLabelText(/2. Revenue/)).toBeNull();
  fireEvent.click(screen.getByText("Save PDF"));
  await waitFor(() => expect(click).toHaveBeenCalledOnce());
  expect(fetch.mock.calls.map(([url]) => url)).toEqual([
    "/api/v1/questions/mine?version=1",
    "/api/v1/questions/mine?version=3",
  ]);
});
