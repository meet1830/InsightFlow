import "@testing-library/jest-dom/vitest";
import { afterEach, expect, it, vi } from "vitest";
import {
  act,
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
} from "@testing-library/react";
import { Workspace } from "./Workspace";
import { Account } from "./Account";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  history.replaceState(null, "", "/");
});
const answer = {
  version: 1,
  latestVersion: 1,
  type: "TABLE",
  definitions: [],
  id: "saved",
  question: "Latest orders",
  columns: ["numeric", "text", "text", "int4"].map((postgresType) => ({
    label: "value",
    postgresType,
  })),
  rows: [["9007199254740993.01", null, "", "0"]],
  truncated: false,
  sql: "SELECT id FROM public.orders WHERE placed_at >= ?",
  parameters: [{ type: "TIMESTAMP", value: "2026-11-01T00:00:00+05:30" }],
  assumptions: ["<b>India time</b>"],
};
function withHistory(fetch: typeof window.fetch, parents = [0, 0, 0]) {
  return (url: string, options: RequestInit) =>
    url.endsWith("/branches")
      ? Promise.resolve(Response.json(parents))
      : url === "/api/v1/questions" && !options.method
        ? Promise.resolve(Response.json({ items: [] }))
        : fetch(url, options);
}
function open(parents?: number[]) {
  const fetch = vi.fn();
  vi.stubGlobal("fetch", withHistory(fetch, parents));
  const expire = vi.fn();
  render(<Workspace csrfToken="token" onExpired={expire} />);
  return { fetch, expire };
}
function ask() {
  if (screen.queryByRole("button", { name: "Retry" })) {
    fireEvent.click(screen.getByRole("button", { name: "Retry" }));
    return;
  }
  fireEvent.change(screen.getByLabelText("Ask a question"), {
    target: { value: answer.question },
  });
  fireEvent.click(screen.getByRole("button", { name: "Ask" }));
}

it("posts only question text with CSRF and preserves positions, precision and evidence", async () => {
  const { fetch } = open();
  fetch.mockResolvedValueOnce(Response.json(answer));
  ask();
  expect(screen.getByRole("button", { name: "Ask" })).toBeDisabled();
  expect(await screen.findByText("9007199254740993.01")).toBeVisible();
  expect(fetch).toHaveBeenCalledWith(
    "/api/v1/questions",
    expect.objectContaining({
      method: "POST",
      headers: expect.objectContaining({ "X-CSRF-TOKEN": "token" }),
      body: JSON.stringify({ question: answer.question }),
    }),
  );
  expect(location.search).toBe("?answer=saved");
  for (const cell of ["NULL", "Empty text", "0"])
    expect(screen.getByText(cell)).toBeVisible();
  fireEvent.click(screen.getByText("SQL, dates and filters"));
  expect(
    (await screen.findByText("SELECT")).closest("code")?.textContent,
  ).toContain("SELECT\n    id");
  fireEvent.click(screen.getByText("Show original SQL"));
  expect(screen.getByText(answer.sql)).toBeVisible();
  expect(screen.getByText(/2026-11-01/)).toBeVisible();
  fireEvent.click(screen.getByText("Model assumptions"));
  expect(screen.getByText("<b>India time</b>")).toBeVisible();
});

it("reopens by ID, pages a preview and clears it on clarification or timeout", async () => {
  history.replaceState(null, "", "/?answer=saved");
  const fetch = vi
    .fn()
    .mockResolvedValueOnce(
      Response.json({
        ...answer,
        truncated: true,
        rows: Array.from({ length: 51 }, (_, i) => [
          String(i),
          null,
          null,
          null,
        ]),
      }),
    )
    .mockResolvedValueOnce(
      Response.json({
        id: "saved",
        question: answer.question,
        type: "CLARIFICATION",
        version: 2,
        latestVersion: 2,
        clarification: "Units or orders?",
      }),
    )
    .mockResolvedValueOnce(
      Response.json(
        { detail: "Query timed out.", requestId: "trace" },
        { status: 504 },
      ),
    );
  vi.stubGlobal("fetch", withHistory(fetch));
  render(<Workspace csrfToken="token" onExpired={vi.fn()} />);
  expect(await screen.findByText(/Partial results/)).toBeVisible();
  expect(fetch).toHaveBeenCalledWith(
    "/api/v1/questions/saved",
    expect.anything(),
  );
  expect(screen.queryByText("50")).toBeNull();
  fireEvent.click(screen.getByRole("button", { name: "Next" }));
  expect(screen.getByText("50")).toBeVisible();
  ask();
  expect(await screen.findByText(/Units or orders/)).toBeVisible();
  expect(screen.queryByRole("table")).toBeNull();
  expect(location.search).toBe("?answer=saved");
  expect(screen.getByLabelText("Reply to this answer")).toHaveValue("");
  ask();
  expect(await screen.findByRole("alert")).toHaveTextContent(
    "Query timed out. Request ID trace",
  );
});

it("distinguishes no matches from a failed request and expires revoked sessions", async () => {
  const { fetch, expire } = open();
  fetch
    .mockResolvedValueOnce(Response.json({ ...answer, rows: [] }))
    .mockResolvedValueOnce(new Response(null, { status: 401 }));
  ask();
  expect(await screen.findByText(/No matching rows/)).toBeVisible();
  await act(async () => ask());
  expect(expire).toHaveBeenCalledOnce();
  expect(screen.queryByRole("table")).toBeNull();
});

it("hides foreign answers and never restores a late response after session loss", async () => {
  history.replaceState(null, "", "/?answer=foreign");
  let resolveLate!: () => void;
  const late = new Promise<Response>((resolve) => {
    resolveLate = () => resolve(Response.json(answer));
  });
  const fetch = vi
    .fn()
    .mockResolvedValueOnce(
      Response.json({
        id: "other",
        analyst: true,
        administrator: true,
        email: "other@example.test",
        csrfToken: "token",
      }),
    )
    .mockResolvedValueOnce(Response.json({}, { status: 404 }))
    .mockReturnValueOnce(late)
    .mockResolvedValueOnce(new Response(null, { status: 401 }));
  vi.stubGlobal("fetch", withHistory(fetch));
  render(<Account />);
  expect(await screen.findByRole("alert")).toHaveTextContent(
    "This answer is unavailable.",
  );
  ask();
  fireEvent.focus(window);
  expect(await screen.findByText("Sign in or create account")).toBeVisible();
  await act(async () => resolveLate());
  expect(screen.queryByRole("table")).toBeNull();
  expect(location.search).toBe("");
});

it.each(["TABLE", "DEFINITION"])(
  "shows exact glossary text for %s answers",
  async (type) => {
    const { fetch } = open();
    const definition = "<b>Net</b> after refunds";
    fetch.mockResolvedValueOnce(
      Response.json({
        ...(type === "TABLE"
          ? answer
          : {
              id: "meaning",
              question: "Define revenue",
              version: 1,
              latestVersion: 1,
            }),
        type,
        definitions: [{ id: "term", term: "Revenue", definition }],
      }),
    );
    ask();
    expect(
      await screen.findByRole("heading", { name: "Shared glossary" }),
    ).toBeVisible();
    expect(screen.getByText("Revenue")).toBeVisible();
    expect(screen.getByText(definition)).toBeVisible();
    expect(Boolean(screen.queryByRole("table"))).toBe(type === "TABLE");
    expect(Boolean(screen.queryByText("SQL, dates and filters"))).toBe(
      type === "TABLE",
    );
  },
);

it("pages private history, retries without losing evidence and refreshes after success", async () => {
  const fetch = vi.fn();
  const summary = {
    id: "saved",
    question: "Latest orders",
    type: "TABLE",
    savedAt: null,
  };
  fetch
    .mockResolvedValueOnce(
      Response.json({ items: [summary], nextCursor: "saved" }),
    )
    .mockResolvedValueOnce(Response.json(answer))
    .mockResolvedValueOnce(new Response(null, { status: 503 }))
    .mockResolvedValueOnce(
      Response.json({
        items: [
          {
            ...summary,
            id: "older",
            type: "DEFINITION",
            question: "Define revenue",
          },
        ],
      }),
    )
    .mockResolvedValueOnce(Response.json({ ...answer, id: "new" }))
    .mockResolvedValueOnce(
      Response.json({
        items: [{ ...summary, id: "new", question: "New answer" }],
      }),
    );
  let intersect: IntersectionObserverCallback;
  vi.stubGlobal(
    "IntersectionObserver",
    class {
      constructor(callback: IntersectionObserverCallback) {
        intersect = callback;
      }
      observe() {}
      disconnect() {}
    },
  );
  vi.stubGlobal("fetch", fetch);
  render(<Workspace csrfToken="token" onExpired={vi.fn()} />);
  fireEvent.click(await screen.findByTitle(/Time unavailable/));
  expect(await screen.findByRole("table")).toBeVisible();
  expect(location.search).toBe("?answer=saved");
  act(() =>
    intersect(
      [{ isIntersecting: true } as IntersectionObserverEntry],
      {} as IntersectionObserver,
    ),
  );
  fireEvent.click(await screen.findByText("Retry history"));
  expect(await screen.findByText("Define revenue")).toBeVisible();
  expect(fetch).toHaveBeenLastCalledWith(
    "/api/v1/questions?cursor=saved",
    expect.objectContaining({ cache: "no-store" }),
  );
  expect(screen.getByRole("table")).toBeVisible();
  fireEvent.click(screen.getByText("New conversation"));
  ask();
  expect(await screen.findByText("New answer")).toBeVisible();
  expect(screen.queryByText("Define revenue")).toBeNull();
});

it("distinguishes empty history and expired access", async () => {
  const expire = vi.fn();
  const fetch = vi
    .fn()
    .mockResolvedValueOnce(Response.json({ items: [] }))
    .mockResolvedValueOnce(new Response(null, { status: 403 }));
  vi.stubGlobal("fetch", fetch);
  render(<Workspace csrfToken="token" onExpired={expire} />);
  expect(await screen.findByText("No conversations yet.")).toBeVisible();
  await act(async () =>
    fireEvent.click(screen.getByLabelText("Refresh history")),
  );
  expect(expire).toHaveBeenCalledOnce();
});

it("retries, cancels edits, versions changes and starts a blank draft", async () => {
  const { fetch } = open();
  fetch
    .mockResolvedValueOnce(Response.json(answer))
    .mockResolvedValueOnce(
      Response.json(
        { detail: "Timed out", conversationId: "saved", version: 2 },
        { status: 504 },
      ),
    )
    .mockResolvedValueOnce(
      Response.json({
        ...answer,
        question: "Edited orders",
        version: 3,
        latestVersion: 3,
      }),
    )
    .mockResolvedValueOnce(
      Response.json({
        id: "saved",
        question: answer.question,
        version: 2,
        latestVersion: 3,
        type: "FAILED",
        detail: "Timed out",
      }),
    )
    .mockResolvedValueOnce(Response.json({ ...answer, latestVersion: 3 }));
  ask();
  fireEvent.click(await screen.findByText("Edit"));
  fireEvent.change(screen.getByRole("textbox"), {
    target: { value: "Discard" },
  });
  fireEvent.click(screen.getByText("Cancel"));
  expect(fetch).toHaveBeenCalledTimes(1);
  expect(screen.getByLabelText("Reply to this answer")).toHaveValue("");
  fireEvent.click(screen.getByText("Retry"));
  expect(await screen.findByRole("alert")).toHaveTextContent("Timed out");
  expect(screen.queryByRole("table")).toBeNull();
  expect(fetch).toHaveBeenLastCalledWith(
    "/api/v1/questions/saved/versions",
    expect.objectContaining({
      method: "POST",
      body: JSON.stringify({ expectedVersion: 1 }),
    }),
  );
  fireEvent.click(screen.getByText("Edit"));
  fireEvent.change(screen.getByRole("textbox"), {
    target: { value: "Edited orders" },
  });
  fireEvent.click(screen.getByText("Save and run"));
  expect(await screen.findByText("3 / 3")).toBeVisible();
  expect(JSON.parse(fetch.mock.calls[2][1].body)).toEqual({
    expectedVersion: 2,
    question: "Edited orders",
  });
  fireEvent.click(screen.getByLabelText("Previous version"));
  expect(await screen.findByText("Timed out")).toBeVisible();
  fireEvent.click(screen.getByLabelText("Previous version"));
  expect(await screen.findByRole("table")).toBeVisible();
  expect(fetch).toHaveBeenLastCalledWith(
    "/api/v1/questions/saved?version=1",
    expect.anything(),
  );
  expect(location.search).toBe("?answer=saved");
  fireEvent.click(screen.getByText("New conversation"));
  expect(screen.getByRole("textbox")).toHaveValue("");
  expect(location.search).toBe("");
  expect(fetch).toHaveBeenCalledTimes(5);
});

it.each([
  ["Use once", "USE_ONCE", false],
  ["Add to glossary", "ADD", false],
  ["Confirm replacement", "REPLACE", true],
] as const)(
  "reviews the evidence and submits only the version and decision for %s",
  async (label, decision, replace) => {
    const { fetch } = open();
    const result = {
      ...answer,
      clarificationPoints: ["Consider shipment time instead."],
      proposal: {
        term: "Latest",
        definition: "Placement time",
        previous: replace ? { definition: "Payment time" } : null,
      },
    };
    fetch
      .mockResolvedValueOnce(Response.json(result))
      .mockResolvedValueOnce(
        Response.json({ ...result, glossaryDecision: decision }),
      );
    ask();
    expect(
      await screen.findByText("Consider shipment time instead."),
    ).toBeVisible();
    expect(screen.getByText("<b>India time</b>")).toBeVisible();
    if (replace) expect(screen.getByText("Payment time")).toBeVisible();
    fireEvent.click(screen.getByRole("button", { name: label }));
    expect(
      await screen.findByText(
        decision === "USE_ONCE"
          ? "Used once. The shared glossary was unchanged."
          : "Saved to the shared glossary.",
      ),
    ).toBeVisible();
    expect(fetch).toHaveBeenLastCalledWith(
      "/api/v1/questions/saved/glossary",
      expect.objectContaining({
        method: "POST",
        body: JSON.stringify({ expectedVersion: 1, decision }),
      }),
    );
    expect(screen.queryByRole("button", { name: label })).toBeNull();
    expect(screen.getByRole("table")).toBeVisible();
  },
);

it("keeps the result visible on a conflict and hides actions on an old version", async () => {
  const { fetch } = open();
  const result = {
    ...answer,
    proposal: { term: "Latest", definition: "Placement time" },
  };
  fetch
    .mockResolvedValueOnce(Response.json(result))
    .mockResolvedValueOnce(
      Response.json({ detail: "Review the new wording." }, { status: 409 }),
    )
    .mockResolvedValueOnce(Response.json({ ...result, latestVersion: 2 }));
  ask();
  fireEvent.click(
    await screen.findByRole("button", { name: "Add to glossary" }),
  );
  expect(await screen.findByRole("alert")).toHaveTextContent(
    "Review the new wording.",
  );
  expect(screen.getByRole("table")).toBeVisible();
  ask();
  expect(await screen.findByText("Latest — Placement time")).toBeVisible();
  expect(screen.queryByRole("button", { name: "Add to glossary" })).toBeNull();
});

vi.mock("./renderChart", () => ({ renderChart: vi.fn() }));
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
  const { renderChart } = await import("./renderChart");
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
  const { renderChart } = await import("./renderChart");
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

const queued = {
  id: answer.id,
  question: answer.question,
  version: 1,
  latestVersion: 1,
  type: "UNCONFIRMED",
  progress: { state: "QUEUED", revision: 0 },
};
function streams() {
  const opened: Stream[] = [];
  class Stream {
    url: string;
    constructor(url: string) {
      this.url = url;
      opened.push(this);
    }
    close = vi.fn();
    onmessage?: React.Dispatch<{ data: string }>;
    onerror?: () => void;
    send(state: string, revision: number, stage?: string) {
      act(() =>
        this.onmessage?.({ data: JSON.stringify({ state, revision, stage }) }),
      );
    }
  }
  vi.stubGlobal("EventSource", Stream);
  return opened;
}

it("follows a saved version, ignores stale events and loads final evidence once", async () => {
  const events = streams();
  const { fetch } = open();
  fetch
    .mockResolvedValueOnce(Response.json(queued, { status: 202 }))
    .mockResolvedValueOnce(Response.json(answer));
  ask();
  expect(await screen.findByText("Waiting for a worker")).toBeVisible();
  await waitFor(() => expect(events).toHaveLength(1));
  expect(events[0].url).toBe("/api/v1/questions/saved/versions/1/events");
  events[0].send("RUNNING", 2, "EXECUTING");
  events[0].send("RUNNING", 1, "GENERATING");
  expect(screen.getByText("Running the query")).toBeVisible();
  expect(screen.queryByText("Retry")).toBeNull();
  events[0].send("RUNNING", 3, "CORRECTING");
  expect(screen.getByText("Correcting SQL")).toBeVisible();
  events[0].send("RUNNING", 4, "REVIEWING_2");
  expect(screen.getByText("Check 2 · Choosing the next step")).toBeVisible();
  events[0].send("COMPLETED", 5);
  expect(await screen.findByText("9007199254740993.01")).toBeVisible();
  expect(events[0].close).toHaveBeenCalled();
  expect(fetch.mock.calls.map(([url]) => url)).toEqual([
    "/api/v1/questions",
    "/api/v1/questions/saved?version=1",
  ]);
});

it("reconnects via a protected read and cancels only on explicit request", async () => {
  const events = streams();
  const { fetch } = open();
  fetch
    .mockResolvedValueOnce(Response.json(queued, { status: 202 }))
    .mockResolvedValueOnce(
      Response.json({
        ...queued,
        progress: { state: "RUNNING", stage: "VALIDATING", revision: 2 },
      }),
    )
    .mockResolvedValueOnce(
      Response.json({
        ...queued,
        progress: { state: "CANCELLED", revision: 4 },
        type: "FAILED",
        detail: "Investigation cancelled.",
      }),
    );
  ask();
  await screen.findByText("Waiting for a worker");
  await waitFor(() => expect(events).toHaveLength(1));
  act(() => events[0].onerror?.());
  expect(
    await screen.findByText("Checking the query", {}, { timeout: 3500 }),
  ).toBeVisible();
  await waitFor(() => expect(events).toHaveLength(2));
  expect(fetch.mock.calls[1][1].method).toBeUndefined();
  fireEvent.click(screen.getByText("Cancel investigation"));
  expect(await screen.findByRole("alert")).toHaveTextContent(
    "Investigation cancelled.",
  );
  expect(fetch).toHaveBeenLastCalledWith(
    "/api/v1/questions/saved/versions/1/cancel",
    expect.objectContaining({
      method: "POST",
      headers: expect.objectContaining({ "X-CSRF-TOKEN": "token" }),
    }),
  );
  expect(screen.getByText("Retry")).toBeVisible();
});

it("detaches a pending stream when leaving and ignores late events", async () => {
  const events = streams();
  const { fetch } = open();
  fetch.mockResolvedValueOnce(Response.json(queued, { status: 202 }));
  ask();
  await screen.findByText("Waiting for a worker");
  fireEvent.click(screen.getByText("New conversation"));
  events[0].send("COMPLETED", 4);
  expect(events[0].close).toHaveBeenCalled();
  expect(fetch).toHaveBeenCalledTimes(1);
  expect(screen.getByLabelText("Ask a question")).toHaveValue("");
});

it("clears private progress if the protected read after streaming loses access", async () => {
  const events = streams();
  const { fetch, expire } = open();
  fetch
    .mockResolvedValueOnce(Response.json(queued, { status: 202 }))
    .mockResolvedValueOnce(new Response(null, { status: 401 }));
  ask();
  await screen.findByText("Waiting for a worker");
  events[0].send("COMPLETED", 5);
  await waitFor(() => expect(expire).toHaveBeenCalledOnce());
  expect(screen.queryByText(answer.question)).toBeNull();
  expect(location.search).toBe("");
  expect(events[0].close).toHaveBeenCalled();
});

it("keeps an overloaded attempt addressable and retries under its version", async () => {
  const { fetch } = open();
  fetch
    .mockResolvedValueOnce(
      Response.json(
        {
          conversationId: "saved",
          version: 1,
          detail: "Investigation queue is full. Retry later.",
        },
        { status: 503 },
      ),
    )
    .mockResolvedValueOnce(
      Response.json({ ...answer, version: 2, latestVersion: 2 }),
    );
  ask();
  expect(await screen.findByRole("alert")).toHaveTextContent("queue is full");
  expect(location.search).toBe("?answer=saved");
  fireEvent.click(screen.getByText("Retry"));
  expect(await screen.findByText("9007199254740993.01")).toBeVisible();
  expect(fetch).toHaveBeenLastCalledWith(
    "/api/v1/questions/saved/versions",
    expect.objectContaining({ body: JSON.stringify({ expectedVersion: 1 }) }),
  );
});

it("shows dependent evidence and asks before expanding scope", async () => {
  const { fetch } = open();
  fetch.mockResolvedValueOnce(
    Response.json({
      ...answer,
      check: { purpose: "Compare sales" },
      investigation: {
        stop: "CLARIFICATION",
        clarification: "Include other states?",
        following: [
          { ...answer, check: { purpose: "Compare refunds", dependsOn: 1 } },
        ],
      },
    }),
  );
  ask();
  expect(await screen.findByText("Include other states?")).toBeVisible();
  expect(screen.getByText("Check 1 · Compare sales")).toBeVisible();
  expect(screen.getByText("Check 2 · Compare refunds")).toBeVisible();
  expect(screen.getByText("Based on check 1")).toBeVisible();
  expect(screen.getAllByRole("table")).toHaveLength(2);
  expect(fetch).toHaveBeenCalledTimes(1);
});

it("links exact findings to saved cells and separates hypotheses from limits", async () => {
  const { fetch } = open();
  fetch.mockResolvedValueOnce(
    Response.json({
      ...answer,
      check: { purpose: "Compare sales" },
      investigation: {
        stop: "INSUFFICIENT",
        following: [
          { ...answer, check: { purpose: "Check volume", dependsOn: 1 } },
        ],
        findings: {
          measured: [
            {
              label: "value",
              current: {
                check: 2,
                row: 1,
                column: 1,
                value: "9007199254740993.01",
              },
            },
          ],
          hypothesis: "Could timing differences affect the comparison?",
          limitations: ["Marketing attribution is missing."],
        },
      },
    }),
  );
  ask();
  const link = await screen.findByRole("link", {
    name: /9007199254740993.01 · Check 2/,
  });
  expect(document.querySelector(link.getAttribute("href")!)).toHaveTextContent(
    "9007199254740993.01",
  );
  expect(screen.getByText("Hypothesis to test")).toBeVisible();
  expect(screen.getByText("Marketing attribution is missing.")).toBeVisible();
  expect(fetch).toHaveBeenCalledTimes(1);
});

it("shows the failed check separately from prior evidence", async () => {
  const { fetch } = open();
  fetch.mockResolvedValueOnce(
    Response.json({
      ...answer,
      check: { purpose: "Compare sales" },
      investigation: { stop: "VALIDATION_FAILED", following: [] },
    }),
  );
  ask();
  expect(await screen.findByText(/Check 2 failed.*incomplete/)).toBeVisible();
  expect(screen.getByRole("table")).toBeVisible();
});

it("links both dates of a comparison to different rows of the same measure", async () => {
  const { fetch } = open();
  const earlier = {
    check: 1,
    row: 1,
    column: 2,
    value: "550",
    period: "2025-11-01",
  };
  const current = { ...earlier, row: 2, value: "481", period: "2026-11-01" };
  fetch.mockResolvedValueOnce(
    Response.json({
      ...answer,
      check: { purpose: "Compare captures" },
      columns: [
        { label: "month", postgresType: "date" },
        { label: "captures", postgresType: "numeric" },
      ],
      rows: [
        [earlier.period, earlier.value],
        [current.period, current.value],
      ],
      investigation: {
        stop: "FINISH",
        following: [],
        findings: {
          measured: [
            { label: "captures", earlier, current, direction: "fell" },
          ],
          limitations: ["Attribution unavailable."],
        },
      },
    }),
  );
  ask();
  expect(await screen.findByText(/captures fell from/)).toBeVisible();
  for (const cell of [earlier, current]) {
    const link = screen.getByRole("link", { name: new RegExp(cell.period) });
    expect(link).toHaveAttribute("href", `#cell-1-1-${cell.row}-2`);
    expect(
      document.querySelector(link.getAttribute("href")!),
    ).toHaveTextContent(cell.value);
  }
});

it("distinguishes an invalid model review from missing evidence", async () => {
  const { fetch } = open();
  fetch.mockResolvedValueOnce(
    Response.json({
      ...answer,
      check: { purpose: "Compare orders" },
      investigation: { stop: "REVIEW_FAILED", following: [] },
    }),
  );
  ask();
  expect(await screen.findByText(/invalid review/)).toBeVisible();
  expect(screen.getByRole("table")).toBeVisible();
  expect(screen.queryByText(/Insufficient evidence/)).not.toBeInTheDocument();
});

it("appends a reply below the original clarification without adding a version arrow", async () => {
  const { fetch } = open([0, 1]);
  fetch
    .mockResolvedValueOnce(
      Response.json({
        ...answer,
        type: "CLARIFICATION",
        clarification: "Which region?",
      }),
    )
    .mockResolvedValueOnce(
      Response.json({
        ...answer,
        question: "Gujarat",
        version: 2,
        latestVersion: 2,
        changes: ["Region · Gujarat"],
      }),
    )
    .mockResolvedValueOnce(Response.json({ ...answer, latestVersion: 2 }));
  ask();
  await screen.findByLabelText("Reply to this answer");
  fireEvent.change(screen.getByLabelText("Reply to this answer"), {
    target: { value: " Gujarat " },
  });
  fireEvent.click(screen.getByRole("button", { name: "Send reply" }));
  expect(await screen.findByText("Region · Gujarat")).toBeVisible();
  expect(fetch).toHaveBeenLastCalledWith(
    "/api/v1/questions/saved/versions",
    expect.objectContaining({
      body: JSON.stringify({ expectedVersion: 1, reply: "Gujarat" }),
    }),
  );
  expect(screen.getByRole("rowheader", { name: "#1" })).toBeVisible();
  expect(screen.getByText("Which region?")).toBeVisible();
  expect(screen.queryByLabelText("Previous version")).toBeNull();
});

it("keeps a stale reply draft and reopens an explanation without a result table", async () => {
  const { fetch } = open();
  fetch
    .mockResolvedValueOnce(Response.json(answer))
    .mockResolvedValueOnce(
      Response.json({ detail: "Conversation changed." }, { status: 409 }),
    )
    .mockResolvedValueOnce(
      Response.json({
        id: answer.id,
        question: "Explain the SQL",
        version: 2,
        latestVersion: 2,
        type: "EXPLANATION",
        detail: "Sorted by placement time.",
      }),
    );
  ask();
  await screen.findByLabelText("Reply to this answer");
  fireEvent.change(screen.getByLabelText("Reply to this answer"), {
    target: { value: "Explain the SQL" },
  });
  fireEvent.click(screen.getByRole("button", { name: "Send reply" }));
  expect(await screen.findByRole("alert")).toHaveTextContent(
    "Conversation changed.",
  );
  expect(screen.getByLabelText("Reply to this answer")).toHaveValue(
    "Explain the SQL",
  );
  fireEvent.click(screen.getByRole("button", { name: "Open latest version" }));
  expect(await screen.findByText("Sorted by placement time.")).toBeVisible();
  expect(screen.queryByRole("table")).toBeNull();
});

it("reopens a saved branch, edits an ancestor and restores the latest continuation without replay", async () => {
  history.replaceState(null, "", "/?answer=saved");
  const fetch = vi.fn();
  const root = { ...answer, latestVersion: 3 };
  const monthly = { ...root, question: "Monthly", version: 2 };
  const quarterly = { ...root, question: "Quarterly", version: 3 };
  const replacement = {
    ...root,
    question: "Different region",
    version: 4,
    latestVersion: 4,
  };
  for (const item of [
    quarterly,
    root,
    replacement,
    { ...root, latestVersion: 4 },
    { ...quarterly, latestVersion: 4 },
    { ...monthly, latestVersion: 4 },
  ]) {
    fetch.mockResolvedValueOnce(Response.json(item));
  }
  vi.stubGlobal("fetch", withHistory(fetch, [0, 1, 1, 0]));
  render(<Workspace csrfToken="token" onExpired={vi.fn()} />);
  await screen.findByText("Quarterly");
  expect(screen.getAllByRole("article")).toHaveLength(2);
  expect(screen.getByText("2 / 2")).toBeVisible();
  fireEvent.click(screen.getAllByText("Edit")[0]);
  fireEvent.change(screen.getByLabelText("Edit question"), {
    target: { value: "Different region" },
  });
  fireEvent.click(screen.getByText("Save and run"));
  await screen.findByRole("heading", { level: 3, name: "Different region" });
  expect(screen.queryByText("Quarterly")).toBeNull();
  expect(JSON.parse(fetch.mock.calls[2][1].body)).toEqual({
    expectedVersion: 3,
    baseVersion: 1,
    question: "Different region",
  });
  fireEvent.click(screen.getByLabelText("Previous version"));
  await screen.findByText("Quarterly");
  expect(
    screen.getByRole("heading", { level: 3, name: root.question }),
  ).toBeVisible();
  fireEvent.click(screen.getAllByLabelText("Previous version")[1]);
  await screen.findByText("Monthly");
  expect(screen.queryByText("Quarterly")).toBeNull();
  expect(
    fetch.mock.calls.filter(([, options]) => options.method === "POST"),
  ).toHaveLength(1);
  fetch.mockResolvedValueOnce(
    Response.json({ detail: "Conversation changed." }, { status: 409 }),
  );
  fireEvent.change(screen.getByLabelText("Reply to this answer"), {
    target: { value: "Compare months" },
  });
  fireEvent.click(screen.getByText("Send reply"));
  await screen.findByText("Conversation changed.");
  expect(JSON.parse(fetch.mock.calls.at(-1)![1].body)).toEqual({
    expectedVersion: 4,
    baseVersion: 2,
    reply: "Compare months",
  });
});

it("clears saved answers when access expires while loading branch metadata", async () => {
  const fetch = vi
    .fn()
    .mockResolvedValueOnce(Response.json(answer))
    .mockResolvedValueOnce(
      Response.json({ ...answer, version: 2, latestVersion: 2 }),
    )
    .mockResolvedValueOnce(new Response(null, { status: 403 }));
  vi.stubGlobal("fetch", (url: string, options: RequestInit) =>
    url.endsWith("/branches")
      ? fetch(url, options)
      : withHistory(fetch)(url, options),
  );
  const expire = vi.fn();
  render(<Workspace csrfToken="token" onExpired={expire} />);
  ask();
  fireEvent.click(await screen.findByText("Retry"));
  await waitFor(() => expect(expire).toHaveBeenCalledOnce());
  expect(screen.queryByRole("table")).toBeNull();
  expect(location.search).toBe("");
});

it("submits a question with Enter and leaves Shift+Enter for a newline", async () => {
  const { fetch } = open();
  fetch.mockResolvedValueOnce(Response.json(answer));
  const field = screen.getByLabelText("Ask a question");
  fireEvent.change(field, { target: { value: answer.question } });
  fireEvent.keyDown(field, { key: "Enter", shiftKey: true });
  expect(fetch).not.toHaveBeenCalled();
  fireEvent.keyDown(field, { key: "Enter" });
  await screen.findByRole("table");
  expect(fetch).toHaveBeenCalledOnce();
});

it("opens a search match on an older branch and restores recent history on clear", async () => {
  const fetch = vi
    .fn()
    .mockResolvedValueOnce(Response.json({ items: [] }))
    .mockResolvedValueOnce(
      Response.json({
        items: [
          {
            id: "saved",
            question: "Latest orders",
            type: "TABLE",
            matchVersion: 1,
          },
        ],
      }),
    )
    .mockResolvedValueOnce(Response.json({ ...answer, latestVersion: 2 }))
    .mockResolvedValueOnce(Response.json([0, 0]))
    .mockResolvedValueOnce(Response.json({ items: [] }));
  vi.stubGlobal("fetch", fetch);
  render(<Workspace csrfToken="token" onExpired={vi.fn()} />);
  await screen.findByText("No conversations yet.");
  const input = screen.getByRole("searchbox");
  fireEvent.change(input, { target: { value: "old" } });
  fireEvent.change(input, { target: { value: "Latest orders" } });
  fireEvent.click(await screen.findByText("Latest orders"));
  expect(await screen.findByRole("table")).toBeVisible();
  expect(fetch.mock.calls.map((call) => call[0])).toEqual([
    "/api/v1/questions",
    "/api/v1/questions?q=Latest+orders",
    "/api/v1/questions/saved?version=1",
    "/api/v1/questions/saved/branches",
  ]);
  fireEvent.change(input, { target: { value: "" } });
  await screen.findByText("No conversations yet.");
  expect(screen.getByRole("table")).toBeVisible();
});
