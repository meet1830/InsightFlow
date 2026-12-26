import { ConnectionStatus } from "@/app/layout/ConnectionStatus";
import { useConnectivity } from "@/lib/connectivity/useConnectivity";
import { apiFetch } from "@/lib/http/apiFetch";
import "@testing-library/jest-dom/vitest";
import {
  act,
  cleanup,
  fireEvent,
  render,
  screen,
} from "@testing-library/react";
import { StrictMode } from "react";
import { afterEach, expect, it, vi } from "vitest";

afterEach(() => {
  cleanup();
  vi.useRealTimers();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});
function Health() {
  const connection = useConnectivity();
  return <ConnectionStatus {...connection} />;
}

it("checks the proxy and recovers on retry", async () => {
  const request = vi
    .fn()
    .mockRejectedValueOnce(new Error("offline"))
    .mockResolvedValueOnce(Response.json({ status: "UP" }));
  vi.stubGlobal("fetch", request);
  render(<Health />);
  expect(screen.getByRole("status")).toHaveTextContent("Connecting");
  await act(async () => {});
  expect(request).toHaveBeenCalledWith("/api/health", expect.anything());
  fireEvent.click(await screen.findByRole("button", { name: "Retry" }));
  expect(await screen.findByText("Connected")).toBeVisible();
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

const advance = (ms: number) =>
  act(async () => {
    await vi.advanceTimersByTimeAsync(ms);
  });
it("runs one startup check even in strict mode and stops after capped recovery", async () => {
  vi.useFakeTimers();
  const request = vi
    .fn()
    .mockRejectedValue(new TypeError())
    .mockResolvedValueOnce(Response.json({ status: "UP" }));
  vi.stubGlobal("fetch", request);
  render(
    <StrictMode>
      <Health />
    </StrictMode>,
  );
  await advance(120000);
  expect(request).toHaveBeenCalledTimes(1);
  await act(async () => {
    await expect(apiFetch("/api/v1/questions", {})).rejects.toThrow();
  });
  expect(screen.getByRole("status")).toHaveTextContent("Server unavailable");
  for (const seconds of [5, 10, 20, 40, 60, 60]) {
    const before = request.mock.calls.length;
    await advance(seconds * 1000 - 1);
    expect(request).toHaveBeenCalledTimes(before);
    await advance(1);
    expect(request).toHaveBeenCalledTimes(before + 1);
  }
  request.mockResolvedValueOnce(Response.json({ status: "UP" }));
  await advance(60000);
  expect(screen.getByRole("status")).toHaveTextContent("Connected");
  const count = request.mock.calls.length;
  await advance(180000);
  expect(request).toHaveBeenCalledTimes(count);
});

it("pauses recovery while hidden or offline and ignores stale probes", async () => {
  vi.useFakeTimers();
  let resolve!: React.Dispatch<Response>;
  const stale = new Promise<Response>((done) => {
    resolve = done;
  });
  const request = vi
    .fn()
    .mockRejectedValueOnce(new TypeError())
    .mockReturnValueOnce(stale)
    .mockResolvedValueOnce(Response.json({ status: "UP" }));
  vi.stubGlobal("fetch", request);
  render(<Health />);
  await advance(0);
  const hidden = vi.spyOn(document, "hidden", "get").mockReturnValue(true);
  fireEvent(document, new Event("visibilitychange"));
  await advance(60000);
  expect(request).toHaveBeenCalledTimes(1);
  hidden.mockReturnValue(false);
  fireEvent(document, new Event("visibilitychange"));
  expect(screen.getByRole("status")).toHaveTextContent("Reconnecting");
  fireEvent(window, new Event("offline"));
  resolve(Response.json({ status: "UP" }));
  await advance(60000);
  expect(screen.getByRole("status")).toHaveTextContent("Offline");
  expect(request).toHaveBeenCalledTimes(2);
  fireEvent(window, new Event("online"));
  await advance(0);
  expect(screen.getByRole("status")).toHaveTextContent("Connected");
});

it("separates proxy failures from application responses and intentional aborts", async () => {
  vi.useFakeTimers();
  const request = vi
    .fn()
    .mockResolvedValueOnce(Response.json({ status: "UP" }));
  vi.stubGlobal("fetch", request);
  render(<Health />);
  await advance(0);
  for (const status of [400, 401, 403, 429, 503]) {
    const response = Response.json({ error: "test" }, { status });
    request.mockResolvedValueOnce(response);
    await act(async () => {
      expect(await apiFetch("/api/v1/me", {})).toBe(response);
    });
    expect(screen.getByRole("status")).toHaveTextContent("Connected");
  }
  request.mockRejectedValueOnce(new DOMException("cancel", "AbortError"));
  await expect(
    apiFetch("/api/v1/me", { signal: AbortSignal.abort() }),
  ).rejects.toThrow();
  expect(screen.getByRole("status")).toHaveTextContent("Connected");
  request.mockResolvedValueOnce(new Response(null, { status: 502 }));
  await act(async () => {
    await apiFetch("/api/v1/me", {});
  });
  expect(screen.getByRole("status")).toHaveTextContent("Server unavailable");
  request.mockResolvedValueOnce(Response.json({}));
  await act(async () => {
    await apiFetch("/api/v1/me", {});
  });
  await advance(90000);
  expect(screen.getByRole("status")).toHaveTextContent("Connected");
  expect(
    request.mock.calls.filter(([url]) => url === "/api/health"),
  ).toHaveLength(1);
});
