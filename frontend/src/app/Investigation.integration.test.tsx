import { answer, ask, open } from "@/app/testing/conversationFixtures";
import "@testing-library/jest-dom/vitest";
import {
  act,
  cleanup,
  fireEvent,
  screen,
  waitFor,
} from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  history.replaceState(null, "", "/");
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
