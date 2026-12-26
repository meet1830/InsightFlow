import { AccountPage } from "@/app/AccountPage";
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
const account = {
  id: "current-id",
  displayName: "Demo User",
  email: "both@example.test",
  administrator: true,
  analyst: true,
  csrfToken: "test",
};

const anonymous = () => new Response(null, { status: 401 });

it("shows current grants and sends the session CSRF token on sign-out", async () => {
  vi.stubGlobal("fetch", vi.fn().mockResolvedValueOnce(Response.json(account)));
  render(<AccountPage />);
  expect(screen.queryByText(account.email)).toBeNull();
  fireEvent.click(await screen.findByText("Demo User"));
  expect(screen.getByText("Administrator")).toBeVisible();
  expect(screen.getByText("Analyst")).toBeVisible();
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
  render(<AccountPage />);
  fireEvent.click(await screen.findByText("Demo User"));
  expect(screen.getByText(account.email)).toBeVisible();
  expect(screen.queryByText("Administrator")).toBeNull();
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
  render(<AccountPage />);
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
  render(<AccountPage />);
  fireEvent.click(await screen.findByText("Demo User"));
  expect(screen.getByText(account.email)).toBeVisible();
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
  render(<AccountPage />);
  fireEvent.click(await screen.findByRole("button", { name: "Manage team" }));
  await screen.findByRole("button", { name: "Refresh team" });
  return fetch;
}

it("offers open registration through Keycloak", async () => {
  vi.stubGlobal("fetch", vi.fn().mockResolvedValueOnce(anonymous()));
  render(<AccountPage />);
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
  expect(await screen.findByText("Demo User")).toBeVisible();
  expect(screen.queryByText(member.email)).toBeNull();
});

it("keeps the guest composer disabled without requesting private history", async () => {
  const fetch = vi.fn().mockResolvedValueOnce(anonymous());
  vi.stubGlobal("fetch", fetch);
  render(<AccountPage />);
  await screen.findByRole("link");
  expect(screen.getByPlaceholderText(/Sign in or register/)).toBeDisabled();
  expect(screen.queryByText("Shared glossary")).toBeNull();
  expect(fetch).toHaveBeenCalledTimes(1);
});

it("uses the fallback profile, closes on Escape and restores keyboard focus", async () => {
  vi.stubGlobal(
    "fetch",
    vi
      .fn()
      .mockResolvedValueOnce(Response.json({ ...account, displayName: "" })),
  );
  render(<AccountPage />);
  const trigger = await screen.findByRole("button", { name: "Account" });
  fireEvent.click(trigger);
  expect(screen.getByText(account.id)).toBeVisible();
  fireEvent.keyDown(screen.getByText(account.id), { key: "Escape" });
  expect(screen.queryByText(account.email)).toBeNull();
  expect(trigger).toHaveFocus();
});

it("uses system appearance until a preference is selected", async () => {
  const media = {
    matches: true,
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
  };
  vi.stubGlobal("matchMedia", () => media);
  vi.stubGlobal("fetch", vi.fn().mockResolvedValueOnce(anonymous()));
  render(<AccountPage />);
  await screen.findByRole("link");
  expect(document.documentElement.dataset.theme).toBe("dark");
  fireEvent.change(screen.getByLabelText("Appearance"), {
    target: { value: "light" },
  });
  expect(document.documentElement.dataset.theme).toBe("light");
  expect(localStorage.getItem("appearance")).toBe("light");
  localStorage.removeItem("appearance");
});

it("hides the workspace during a failed session check and restores the same analyst's draft", async () => {
  vi.stubGlobal(
    "fetch",
    vi
      .fn()
      .mockResolvedValueOnce(Response.json(account))
      .mockRejectedValueOnce(new TypeError())
      .mockResolvedValueOnce(Response.json(account)),
  );
  render(<AccountPage />);
  await screen.findByText("Demo User");
  const draft = await screen.findByRole("textbox", { name: "Ask a question" });
  fireEvent.change(draft, { target: { value: "Draft orders" } });
  fireEvent.focus(window);
  await screen.findByText("Could not check your session.");
  expect(draft).not.toBeVisible();
  fireEvent(window, new Event("insightflow-recovered"));
  await waitFor(() => expect(draft).toBeVisible());
  expect(draft).toHaveValue("Draft orders");
});
