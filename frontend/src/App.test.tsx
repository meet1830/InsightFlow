import "@testing-library/jest-dom/vitest";
import { afterEach, expect, it, vi } from "vitest";
import { cleanup, render, screen, fireEvent } from "@testing-library/react";
import { App } from "./App";

vi.mock("./features/auth/Session", () => ({ Session: () => null }));
afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});
it("checks the proxy and recovers on retry", async () => {
  const request = vi
    .fn()
    .mockRejectedValueOnce(new Error("offline"))
    .mockResolvedValueOnce(Response.json({ status: "UP" }));
  vi.stubGlobal("fetch", request);
  render(<App />);
  expect(screen.getByRole("status")).toHaveTextContent("Checking");
  expect(request).toHaveBeenCalledWith(
    "/api/health",
    expect.objectContaining({ credentials: "omit" }),
  );
  fireEvent.click(await screen.findByRole("button", { name: "Retry" }));
  expect(await screen.findByText("Available")).toBeVisible();
});
it.each([
  new Response("<html>"),
  Response.json({ status: "DOWN" }),
  Response.json({ status: "UP" }, { status: 503 }),
])("rejects invalid or unhealthy responses", async (response) => {
  vi.stubGlobal("fetch", vi.fn().mockResolvedValue(response));
  render(<App />);
  expect(await screen.findByText("Unavailable")).toBeVisible();
});
