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
