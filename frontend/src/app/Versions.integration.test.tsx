import { ConversationWorkspace } from "@/app/ConversationWorkspace";
import {
  answer,
  ask,
  open,
  withHistory,
} from "@/app/testing/conversationFixtures";
import "@testing-library/jest-dom/vitest";
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
} from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  history.replaceState(null, "", "/");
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
  render(<ConversationWorkspace csrfToken="token" onExpired={vi.fn()} />);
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
  render(<ConversationWorkspace csrfToken="token" onExpired={expire} />);
  ask();
  fireEvent.click(await screen.findByText("Retry"));
  await waitFor(() => expect(expire).toHaveBeenCalledOnce());
  expect(screen.queryByRole("table")).toBeNull();
  expect(location.search).toBe("");
});
