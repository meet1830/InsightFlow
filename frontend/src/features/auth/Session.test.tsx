import { StrictMode } from "react";
import "@testing-library/jest-dom/vitest";
import { afterEach, expect, it, vi } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";
import { Session } from "./Session";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  history.replaceState(null, "", "/");
});
function signedIn(roles: string[]) {
  const request = vi
    .fn()
    .mockResolvedValueOnce(
      Response.json({ username: "demo", roles, csrf: "fixture" }),
    );
  vi.stubGlobal("fetch", request);
  return request;
}

it("keeps private routes hidden until authenticated", async () => {
  history.replaceState(null, "", "/workspace/101");
  vi.stubGlobal(
    "fetch",
    vi.fn().mockResolvedValue(new Response(null, { status: 401 })),
  );
  render(<Session />);
  expect(
    await screen.findByRole("link", { name: "Sign in with Keycloak" }),
  ).toHaveAttribute("href", "/api/login/keycloak");
  expect(screen.queryByText("Workspace")).toBeNull();
});
it("links owned conversations and submits the CSRF token on logout", async () => {
  signedIn(["ANALYST"]).mockResolvedValueOnce(
    Response.json([{ id: "101", title: "Revenue" }]),
  );
  render(<Session />);
  expect(await screen.findByText("Revenue")).toHaveAttribute(
    "href",
    "/workspace/101",
  );
  expect(screen.queryByText("Administration")).toBeNull();
  const form = screen.getByText("Sign out").closest("form")!;
  expect(form).toHaveAttribute("action", "/api/logout");
  expect(new FormData(form).get("_csrf")).toBe("fixture");
});
it("opens administration for administrators", async () => {
  signedIn(["ADMIN"]).mockResolvedValueOnce(
    Response.json({ sourceStatus: "Ready" }),
  );
  render(<Session />);
  expect(await screen.findByText("Ready")).toBeVisible();
  expect(screen.queryByText("Workspace")).toBeNull();
});
it("denies a direct admin visit without loading the summary", async () => {
  history.replaceState(null, "", "/admin");
  const request = signedIn(["ANALYST"]);
  render(<Session />);
  expect(await screen.findByText(/Access denied/)).toBeVisible();
  expect(request).toHaveBeenCalledTimes(1);
});
it("handles unknown or foreign conversations identically", async () => {
  history.replaceState(null, "", "/workspace/102");
  signedIn(["ANALYST"]).mockResolvedValueOnce(
    new Response(null, { status: 404 }),
  );
  render(<Session />);
  expect(await screen.findByText("Conversation not found.")).toBeVisible();
});
it("offers recovery on proxy failure", async () => {
  vi.stubGlobal(
    "fetch",
    vi.fn().mockResolvedValue(new Response("<html>", { status: 502 })),
  );
  render(<Session />);
  expect(await screen.findByText("Try again")).toBeVisible();
});

it("initializes the session only once during Strict Mode effect replay", async () => {
  const request = signedIn([]);
  render(
    <StrictMode>
      <Session />
    </StrictMode>,
  );
  expect(await screen.findByText("Sign out")).toBeVisible();
  expect(request).toHaveBeenCalledTimes(1);
});

it.each([
  ["/workspace", "ANALYST", { title: "not a list" }],
  ["/workspace/101", "ANALYST", { id: "101", title: 42 }],
  ["/admin", "ADMIN", { sourceStatus: {} }],
] as const)("handles malformed data on %s", async (path, role, data) => {
  history.replaceState(null, "", path);
  signedIn([role]).mockResolvedValueOnce(Response.json(data));
  render(<Session />);
  expect(await screen.findByText("Unable to open this page.")).toBeVisible();
});
