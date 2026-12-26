import { AccountPage } from "@/app/AccountPage";
import { Glossary } from "@/features/glossary/components/Glossary";
import "@testing-library/jest-dom/vitest";
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
} from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";

vi.mock("@/features/conversations/history/ConversationHistory", () => ({
  ConversationHistory: () => null,
}));

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});
const entry = {
  id: "one",
  term: "AOV",
  definition: "<b>Average</b>",
  version: 0,
  editor: "Analyst 2",
  changedAt: "2026-12-22T10:00:00Z",
};

const page = (entries = [entry], hasNext = false) =>
  Response.json({ entries, hasNext, alias: "Analyst 1" });
const click = async (name: string) =>
  fireEvent.click(await screen.findByRole("button", { name }));
const type = (name: string, value: string) =>
  fireEvent.change(screen.getByLabelText(name), { target: { value } });
function mount(...responses: Response[]) {
  const fetch = vi.fn();
  for (const response of responses) fetch.mockResolvedValueOnce(response);
  vi.stubGlobal("fetch", fetch);
  const onExpired = vi.fn();
  render(<Glossary csrfToken="token" onExpired={onExpired} />);
  return { fetch, onExpired };
}

it("opens the glossary on demand and searches literally across pages", async () => {
  const fetch = vi
    .fn()
    .mockResolvedValueOnce(
      Response.json({
        id: "a",
        email: "a@example.test",
        administrator: false,
        analyst: true,
        csrfToken: "csrf",
      }),
    )
    .mockResolvedValueOnce(page())
    .mockResolvedValueOnce(page())
    .mockResolvedValueOnce(page([entry], true))
    .mockResolvedValueOnce(page([]));
  vi.stubGlobal("fetch", fetch);
  render(<AccountPage />);
  await click("Shared glossary");
  expect(await screen.findByText("<b>Average</b>")).toBeVisible();
  expect(screen.getByText(/You are Analyst 1/)).toBeVisible();
  expect(screen.getByText(/Analyst 2/)).toBeVisible();
  await click("Edit AOV");
  type("Definition", "My draft");
  await click("Workspace");
  await click("Shared glossary");
  expect(screen.getByLabelText("Definition")).toHaveValue("My draft");
  await click("Cancel");
  await screen.findByText("<b>Average</b>");
  type("Search glossary", "50%");
  await click("Search");
  await click("Next");
  expect(await screen.findByText("No terms found.")).toBeVisible();
  expect(fetch.mock.calls.at(-1)?.[0]).toBe("/api/v1/glossary?q=50%25&page=1");
});

it("preserves a draft on duplicate and sends only authoring fields on create", async () => {
  const { fetch } = mount(
    page([]),
    Response.json({ errorCode: "DUPLICATE" }, { status: 409 }),
    Response.json(entry, { status: 201 }),
    page(),
  );
  await screen.findByText("No terms found.");
  await click("Add term");
  type("Term", "AOV");
  type("Definition", "Average");
  await click("Create term");
  expect(await screen.findByRole("alert")).toHaveTextContent("already exists");
  expect(screen.getByLabelText("Definition")).toHaveValue("Average");
  type("Term", "Order value");
  await click("Create term");
  expect(await screen.findByText("Term saved.")).toBeVisible();
  expect(fetch.mock.calls[2][1]).toMatchObject({
    method: "POST",
    headers: { "X-CSRF-TOKEN": "token" },
    body: JSON.stringify({ term: "Order value", definition: "Average" }),
  });
});

it("requires explicit comparison before resubmitting a stale draft", async () => {
  const latest = { ...entry, version: 1, definition: "Revised" };
  const { fetch } = mount(
    page(),
    Response.json({ errorCode: "STALE" }, { status: 409 }),
    Response.json(latest),
    Response.json({ ...latest, version: 2 }),
    page(),
  );
  await click("Edit AOV");
  type("Definition", "My draft");
  await click("Save changes");
  await click("Load latest version");
  expect(await screen.findByText("Revised")).toBeVisible();
  expect(screen.getByLabelText("Definition")).toHaveValue("My draft");
  expect(screen.getByRole("button", { name: "Save changes" })).toBeDisabled();
  await click("Keep my draft for review");
  await click("Save changes");
  await screen.findByText("Term saved.");
  expect(fetch.mock.calls[3][0]).toBe("/api/v1/glossary/one");
  expect(JSON.parse(fetch.mock.calls[3][1].body)).toEqual({
    term: "AOV",
    definition: "My draft",
    version: 1,
  });
});

it("confirms deletion and sends the displayed version", async () => {
  const { fetch } = mount(
    page(),
    new Response(null, { status: 204 }),
    page([]),
  );
  vi.stubGlobal(
    "confirm",
    vi.fn().mockReturnValueOnce(false).mockReturnValueOnce(true),
  );
  await click("Delete AOV");
  expect(fetch).toHaveBeenCalledTimes(1);
  await click("Delete AOV");
  expect(await screen.findByText("Term deleted.")).toBeVisible();
  expect(fetch.mock.calls[1]).toEqual([
    "/api/v1/glossary/one?version=0",
    expect.objectContaining({
      method: "DELETE",
      headers: { "X-CSRF-TOKEN": "token" },
    }),
  ]);
});

it("refreshes access when the session is revoked", async () => {
  const { onExpired } = mount(new Response(null, { status: 401 }));
  await waitFor(() => expect(onExpired).toHaveBeenCalledOnce());
});
