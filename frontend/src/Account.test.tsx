vi.mock("./AnswerHistory", () => ({ AnswerHistory: () => null }));
import "@testing-library/jest-dom/vitest";
import { afterEach, expect, it, vi } from "vitest";
import {
  cleanup,
  render,
  screen,
  fireEvent,
  waitFor,
} from "@testing-library/react";
import { Account } from "./Account";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});
const account = {
  id: "current-id",
  email: "both@example.test",
  administrator: true,
  analyst: true,
  csrfToken: "test",
};
const anonymous = () => new Response(null, { status: 401 });

it("shows current grants and sends the session CSRF token on sign-out", async () => {
  vi.stubGlobal("fetch", vi.fn().mockResolvedValueOnce(Response.json(account)));
  render(<Account />);
  expect(await screen.findByText(/Manage users/)).toBeVisible();
  expect(screen.getByText(/Analyze data/)).toBeVisible();
  const form = screen.getByRole("button", { name: "Sign out" }).closest("form");
  expect(form).toHaveAttribute("action", "/api/v1/logout");
  expect(form).toHaveAttribute("method", "post");
  expect(form?.querySelector('input[name="_csrf"]')).toHaveValue("test");
});

it("clears a stale session on focus", async () => {
  vi.stubGlobal(
    "fetch",
    vi
      .fn()
      .mockResolvedValueOnce(
        Response.json({ ...account, administrator: false }),
      )
      .mockResolvedValueOnce(anonymous()),
  );
  render(<Account />);
  expect(await screen.findByText(account.email)).toBeVisible();
  expect(screen.queryByText(/Manage users/)).toBeNull();
  fireEvent.focus(window);
  expect(await screen.findByRole("link")).toBeVisible();
  expect(screen.queryByText(account.email)).toBeNull();
});

it("recovers from malformed session responses", async () => {
  vi.stubGlobal(
    "fetch",
    vi
      .fn()
      .mockResolvedValueOnce(Response.json({}))
      .mockResolvedValueOnce(anonymous()),
  );
  render(<Account />);
  fireEvent.click(await screen.findByRole("button", { name: "Check session" }));
  expect(await screen.findByRole("link")).toBeVisible();
});

it("rechecks access when another tab signs out", async () => {
  vi.stubGlobal(
    "fetch",
    vi
      .fn()
      .mockResolvedValueOnce(Response.json(account))
      .mockResolvedValueOnce(anonymous()),
  );
  render(<Account />);
  expect(await screen.findByText(account.email)).toBeVisible();
  const otherTab = new BroadcastChannel("insightflow-session");
  otherTab.postMessage("logout");
  otherTab.close();
  expect(await screen.findByRole("link")).toBeVisible();
  expect(screen.queryByText(account.email)).toBeNull();
});

const member = {
  id: "member-id",
  email: "outside@example.test",
  administrator: false,
  analyst: true,
  self: false,
};

async function openTeam(...responses: Response[]) {
  const fetch = vi.fn().mockResolvedValueOnce(Response.json(account));
  for (const response of responses) fetch.mockResolvedValueOnce(response);
  vi.stubGlobal("fetch", fetch);
  render(<Account />);
  fireEvent.click(await screen.findByRole("button", { name: "Manage team" }));
  await screen.findByRole("button", { name: "Refresh team" });
  return fetch;
}

it("offers open registration through Keycloak", async () => {
  vi.stubGlobal("fetch", vi.fn().mockResolvedValueOnce(anonymous()));
  render(<Account />);
  expect(
    await screen.findByRole("link", { name: /create account/ }),
  ).toHaveAttribute("href", "/oauth2/authorization/keycloak");
  expect(screen.getByText(/sample email/)).toBeVisible();
});

it("confirms role changes and removal with the account ID and refreshes the list", async () => {
  const ok = () => new Response(null, { status: 204 });
  const fetch = await openTeam(
    Response.json([member]),
    ok(),
    Response.json([{ ...member, administrator: true }]),
    ok(),
    Response.json([member]),
    ok(),
    Response.json([]),
  );
  const confirm = vi.fn().mockReturnValueOnce(false).mockReturnValue(true);
  vi.stubGlobal("confirm", confirm);
  const promote = screen.getByRole("button", { name: /Make admin/ });
  fireEvent.click(promote);
  expect(fetch).toHaveBeenCalledTimes(2);
  expect(confirm).toHaveBeenCalledWith(expect.stringContaining(member.id));
  fireEvent.click(promote);
  fireEvent.click(
    await screen.findByRole("button", { name: /Remove admin access/ }),
  );
  await screen.findByRole("button", { name: /Make admin/ });
  fireEvent.click(
    screen.getByRole("button", { name: "Remove " + member.email }),
  );
  expect(await screen.findByText(/No other members/)).toBeVisible();
  for (const [method, suffix] of [
    ["PUT", "/admin"],
    ["DELETE", "/admin"],
    ["DELETE", ""],
  ]) {
    expect(fetch).toHaveBeenCalledWith(
      "/api/v1/team/member-id" + suffix,
      expect.objectContaining({ method, headers: { "X-CSRF-TOKEN": "test" } }),
    );
  }
});

it("hides self-management and keeps the last list after a failed change", async () => {
  await openTeam(
    Response.json([{ ...account, self: true }, member]),
    new Response(null, { status: 503 }),
  );
  expect(screen.queryByRole("button", { name: /both@/ })).toBeNull();
  vi.stubGlobal("confirm", () => true);
  fireEvent.click(screen.getByRole("button", { name: /Make admin/ }));
  expect(await screen.findByRole("alert")).toHaveTextContent(
    /Could not confirm/,
  );
  expect(screen.getByText(member.email)).toBeVisible();
});

it("clears the team when management permission is lost", async () => {
  await openTeam(
    Response.json([member]),
    new Response(null, { status: 403 }),
    Response.json({ ...account, administrator: false }),
  );
  fireEvent.click(screen.getByRole("button", { name: "Refresh team" }));
  await waitFor(() => expect(screen.queryByText(member.email)).toBeNull());
  expect(await screen.findByText(/Analyze data/)).toBeVisible();
  expect(screen.queryByText(member.email)).toBeNull();
});
