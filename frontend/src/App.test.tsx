import "@testing-library/jest-dom/vitest";
import { afterEach, expect, it, vi } from "vitest";
import { cleanup, render, screen, fireEvent } from "@testing-library/react";
import { Health } from "./App";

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
  render(<Health />);
  expect(screen.getByRole("status")).toHaveTextContent("Checking");
  expect(request).toHaveBeenCalledWith("/api/health", expect.anything());
  fireEvent.click(await screen.findByRole("button", { name: "Retry" }));
  expect(await screen.findByText("All systems operational")).toBeVisible();
});
it.each([
  new Response("<html>"),
  Response.json({ status: "DOWN" }),
  Response.json({ status: "UP" }, { status: 503 }),
])("rejects invalid or unhealthy responses", async (response) => {
  vi.stubGlobal("fetch", vi.fn().mockResolvedValue(response));
  render(<Health />);
  expect(await screen.findByText("Server unavailable")).toBeVisible();
});
