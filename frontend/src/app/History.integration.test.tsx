import { ConversationWorkspace } from "@/app/ConversationWorkspace";
import { answer, ask } from "@/app/testing/conversationFixtures";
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
  render(<ConversationWorkspace csrfToken="token" onExpired={vi.fn()} />);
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
  render(<ConversationWorkspace csrfToken="token" onExpired={expire} />);
  expect(await screen.findByText("No conversations yet.")).toBeVisible();
  await act(async () =>
    fireEvent.click(screen.getByLabelText("Refresh history")),
  );
  expect(expire).toHaveBeenCalledOnce();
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
  render(<ConversationWorkspace csrfToken="token" onExpired={vi.fn()} />);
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
