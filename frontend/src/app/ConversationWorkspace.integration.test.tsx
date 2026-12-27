import { AccountPage } from "@/app/AccountPage";
import { ConversationWorkspace } from "@/app/ConversationWorkspace";
import {
  answer,
  ask,
  open,
  withHistory,
} from "@/app/testing/conversationFixtures";
import "@testing-library/jest-dom/vitest";
import {
  act,
  cleanup,
  fireEvent,
  render,
  screen,
} from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  history.replaceState(null, "", "/");
});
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
    (await screen.findByText("SELECT", {}, { timeout: 3000 })).closest("code")
      ?.textContent,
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
  render(<ConversationWorkspace csrfToken="token" onExpired={vi.fn()} />);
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
  let submissionSignal: AbortSignal | null | undefined;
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
    .mockImplementationOnce((_url: string, options: RequestInit) => {
      submissionSignal = options.signal;
      return late;
    })
    .mockResolvedValueOnce(new Response(null, { status: 401 }));
  vi.stubGlobal("fetch", withHistory(fetch));
  render(<AccountPage />);
  expect(await screen.findByRole("alert")).toHaveTextContent(
    "This answer is unavailable.",
  );
  ask();
  expect(submissionSignal?.aborted).toBe(false);
  fireEvent.focus(window);
  expect(await screen.findByText("Sign in or create account")).toBeVisible();
  expect(submissionSignal?.aborted).toBe(true);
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
