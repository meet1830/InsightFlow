import "@testing-library/jest-dom/vitest";
import { afterEach, expect, it, vi } from "vitest";
import { cleanup, render, screen, fireEvent } from "@testing-library/react";
import { Account } from "./Account";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});
const account = {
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
  signedInBefore: false,
  removable: true,
};

async function openTeam(...responses: Response[]) {
  const fetch = vi.fn().mockResolvedValueOnce(Response.json(account));
  for (const response of responses) fetch.mockResolvedValueOnce(response);
  vi.stubGlobal("fetch", fetch);
  render(<Account />);
  fireEvent.click(await screen.findByRole("button", { name: "Manage team" }));
  await screen.findByRole("textbox");
  return fetch;
}

function submitEmail() {
  fireEvent.change(screen.getByRole("textbox"), {
    target: { value: member.email },
  });
  fireEvent.click(screen.getByRole("button", { name: "Add analyst" }));
}

it("refreshes after admission and confirms removal before sending the CSRF-protected delete", async () => {
  const fetch = await openTeam(
    Response.json([]),
    new Response(null, { status: 201 }),
    Response.json([member]),
    new Response(null, { status: 204 }),
    Response.json([]),
  );
  submitEmail();
  expect(await screen.findByText(/Awaiting first sign-in/)).toBeVisible();
  expect(fetch).toHaveBeenCalledWith(
    "/api/v1/team",
    expect.objectContaining({
      method: "POST",
      body: JSON.stringify({ email: member.email }),
      headers: expect.objectContaining({ "X-CSRF-TOKEN": "test" }),
    }),
  );
  const confirm = vi.fn().mockReturnValueOnce(false).mockReturnValueOnce(true);
  vi.stubGlobal("confirm", confirm);
  const remove = screen.getByRole("button", { name: "Remove " + member.email });
  fireEvent.click(remove);
  expect(confirm).toHaveBeenCalledWith(expect.stringContaining(member.email));
  expect(fetch).toHaveBeenCalledTimes(4);
  fireEvent.click(remove);
  expect(await screen.findByText("Team members (0)")).toBeVisible();
  expect(fetch).toHaveBeenCalledWith(
    "/api/v1/team/member-id",
    expect.objectContaining({
      method: "DELETE",
      headers: expect.objectContaining({ "X-CSRF-TOKEN": "test" }),
    }),
  );
});

it("keeps protected accounts read-only and reports duplicate and failed writes", async () => {
  await openTeam(
    Response.json([{ ...member, removable: false }]),
    new Response(null, { status: 409 }),
    new Response(null, { status: 503 }),
  );
  expect(screen.queryByRole("button", { name: /Remove/ })).toBeNull();
  submitEmail();
  expect(await screen.findByRole("alert")).toHaveTextContent(/already belongs/);
  submitEmail();
  expect(await screen.findByText(/Could not confirm/)).toBeVisible();
  expect(screen.getByText(member.email)).toBeVisible();
});

it("clears the team on session loss", async () => {
  await openTeam(Response.json([member]), anonymous(), anonymous());
  fireEvent.click(screen.getByRole("button", { name: "Refresh team" }));
  expect(await screen.findByRole("link")).toBeVisible();
  expect(screen.queryByText(member.email)).toBeNull();
});
