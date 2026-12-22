import "@testing-library/jest-dom/vitest";
import { afterEach, expect, it, vi } from "vitest";
import {
  act,
  cleanup,
  fireEvent,
  render,
  screen,
} from "@testing-library/react";
import { Workspace } from "./Workspace";
import { Account } from "./Account";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  history.replaceState(null, "", "/");
});
const answer = {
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
function open() {
  const fetch = vi.fn();
  vi.stubGlobal("fetch", fetch);
  const expire = vi.fn();
  render(<Workspace csrfToken="token" onExpired={expire} />);
  return { fetch, expire };
}
function ask() {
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
    .mockResolvedValueOnce(Response.json({ clarification: "Units or orders?" }))
    .mockResolvedValueOnce(
      Response.json(
        { detail: "Query timed out.", requestId: "trace" },
        { status: 504 },
      ),
    );
  vi.stubGlobal("fetch", fetch);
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
  expect(location.search).toBe("");
  expect(screen.getByLabelText("Ask a question")).toHaveValue(answer.question);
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
  vi.stubGlobal("fetch", fetch);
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
          : { id: "meaning", question: "Define revenue" }),
        type,
        definitions: [{ id: "term", term: "Revenue", definition }],
      }),
    );
    ask();
    expect(await screen.findByText("Shared glossary")).toBeVisible();
    expect(screen.getByText("Revenue")).toBeVisible();
    expect(screen.getByText(definition)).toBeVisible();
    expect(Boolean(screen.queryByRole("table"))).toBe(type === "TABLE");
    expect(Boolean(screen.queryByText("SQL, dates and filters"))).toBe(
      type === "TABLE",
    );
  },
);
