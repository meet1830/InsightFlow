import { ConversationWorkspace } from "@/app/ConversationWorkspace";
import { fireEvent, render, screen } from "@testing-library/react";
import { vi } from "vitest";

export const answer = {
  version: 1,
  latestVersion: 1,
  type: "TABLE",
  definitions: [],
  id: "saved",
  question: "Latest orders",
  columns: ["numeric", "text", "text", "int4"].map((postgresType) => ({
    label: "value",
    postgresType,
  })),
  rows: [["9007199254740993.01", null, "", "0"]],
  truncated: false,
  sql: "SELECT id FROM public.orders WHERE created_at >= ?",
  parameters: [{ type: "TIMESTAMP", value: "2026-11-01T00:00:00+05:30" }],
  assumptions: ["<b>India time</b>"],
};

export function withHistory(fetch: typeof window.fetch, parents = [0, 0, 0]) {
  return (url: string, options: RequestInit) =>
    url.endsWith("/branches")
      ? Promise.resolve(Response.json(parents))
      : url === "/api/v1/questions" && !options.method
        ? Promise.resolve(Response.json({ items: [] }))
        : fetch(url, options);
}

export function open(parents?: number[]) {
  const fetch = vi.fn();
  vi.stubGlobal("fetch", withHistory(fetch, parents));
  const expire = vi.fn();
  render(<ConversationWorkspace csrfToken="token" onExpired={expire} />);
  return { fetch, expire };
}

export function ask() {
  if (screen.queryByRole("button", { name: "Retry" })) {
    fireEvent.click(screen.getByRole("button", { name: "Retry" }));
    return;
  }
  fireEvent.change(screen.getByLabelText("Ask a question"), {
    target: { value: answer.question },
  });
  fireEvent.click(screen.getByRole("button", { name: "Ask" }));
}
