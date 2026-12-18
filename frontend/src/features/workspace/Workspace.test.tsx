import { afterEach, expect, it, vi } from "vitest";
import {
  act,
  cleanup,
  render,
  screen,
  waitFor,
  fireEvent,
} from "@testing-library/react";
import { Workspace } from "./Workspace";
import { points } from "./Chart";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  window.history.replaceState(null, "", "/");
});

it("leaves gaps between missing months and preserves numeric zero", () => {
  expect(
    points([
      { month: "2026-06-01", netInr: 0 },
      { month: "2026-08-01", netInr: 10 },
    ]).values,
  ).toEqual([0, null, 10]);
});

it("ignores stale progress and removes previews when a stream fails", async () => {
  const status = {
    analysisId: "42",
    conversationId: "42",
    stage: "PLANNING",
    active: true,
    sequence: 1,
    received: 0,
    details: {},
  };
  const item = { id: "42", title: "Trend" };
  const source = {
    close: vi.fn(),
    onmessage: vi.fn(),
  };
  vi.stubGlobal(
    "EventSource",
    class {
      constructor() {
        return source;
      }
    },
  );
  vi.stubGlobal(
    "fetch",
    vi.fn(async (path: string) =>
      Response.json(
        path.endsWith("conversations")
          ? [item]
          : path.includes("analyses")
            ? status
            : item,
      ),
    ),
  );
  render(<Workspace selected="42" csrf="token" />);
  await screen.findByText("PLANNING");
  const send = (data: unknown) =>
    act(() => source.onmessage({ data: JSON.stringify(data) }));
  send({
    ...status,
    stage: "EXECUTING",
    sequence: 2,
    received: 1,
    details: { preview: [{ category: "Shoes", percent: 0 }] },
  });
  await screen.findByText("Shoes");
  send(status);
  expect(screen.queryByText("PLANNING")).toBeNull();
  send({ ...status, active: false, stage: "TIMEOUT", sequence: 3 });
  await screen.findByText("TIMEOUT");
  expect(screen.queryByText("Shoes")).toBeNull();
  expect(source.close).toHaveBeenCalled();
});

it("posts with CSRF and displays applied defaults on clarification", async () => {
  const clarification = {
    analysisId: "5",
    conversationId: "5",
    sequence: 3,
    active: false,
    stage: "CLARIFICATION",
    details: {
      message: "Which period?",
      applied: [
        { parameter: "Scope", value: "All regions", origin: "DEFAULT" },
      ],
    },
  };
  const request = vi.fn(async (path: string) =>
    Response.json(
      path.includes("analyses")
        ? clarification
        : path.endsWith("conversations")
          ? []
          : { id: "5", title: "Revenue" },
    ),
  );
  vi.stubGlobal("fetch", request);
  render(<Workspace csrf="test-token" />);
  fireEvent.change(screen.getByLabelText("Question"), {
    target: { value: "Revenue" },
  });
  fireEvent.click(screen.getByText("Analyze"));
  await waitFor(() =>
    expect(request).toHaveBeenCalledWith(
      "/api/v1/analyses",
      expect.objectContaining({
        method: "POST",
        headers: expect.objectContaining({ "X-CSRF-TOKEN": "test-token" }),
      }),
    ),
  );
  await screen.findByText("Which period?");
  expect(screen.getByText("All regions")).toBeTruthy();
});

it("restores the cited definition without requesting rows or offering SQL", async () => {
  const item = { id: "63", title: "How are refunds counted?" };
  const status = {
    analysisId: "63",
    conversationId: "63",
    sequence: 3,
    active: false,
    stage: "DEFINITION",
    details: {
      citation: {
        title: "Net revenue",
        text: "By original order month.",
        revision: 1,
        source: "F003",
      },
    },
  };
  const fetcher = vi.fn(async (path: string) =>
    Response.json(
      path.endsWith("conversations")
        ? [item]
        : path.includes("analyses")
          ? status
          : item,
    ),
  );
  vi.stubGlobal("fetch", fetcher);
  render(<Workspace selected="63" csrf="token" />);
  await screen.findByText("Definition v1 · F003");
  expect(screen.getByText("By original order month.")).toBeTruthy();
  expect(screen.queryByText("SQL")).toBeNull();
  expect(fetcher.mock.calls.some(([path]) => path.includes("/rows"))).toBe(
    false,
  );
});
