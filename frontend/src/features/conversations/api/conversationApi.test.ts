import { afterEach, expect, it, vi } from "vitest";
import {
  conversationUrl,
  readVersion,
  requestConversation,
} from "./conversationApi";

afterEach(() => vi.unstubAllGlobals());

it("preserves an encoded conversation ID and rejects a mismatched saved version", async () => {
  const fetch = vi.fn().mockResolvedValue(
    Response.json({
      type: "CLARIFICATION",
      question: "Orders",
      clarification: "Which dates?",
      id: "a/b",
      version: 1,
      latestVersion: 2,
    }),
  );
  vi.stubGlobal("fetch", fetch);
  await expect(readVersion("a/b", 2, undefined, vi.fn())).rejects.toThrow();
  expect(fetch).toHaveBeenCalledWith(
    "/api/v1/questions/a%2Fb?version=2",
    expect.objectContaining({ cache: "no-store" }),
  );
});
it("reports stale submissions without turning them into saved answers", async () => {
  vi.stubGlobal(
    "fetch",
    vi
      .fn()
      .mockResolvedValue(
        Response.json({ detail: "Stale", requestId: "test" }, { status: 409 }),
      ),
  );
  await expect(
    requestConversation(
      conversationUrl("one") + "/versions",
      new AbortController().signal,
      { body: { expectedVersion: 1 }, text: "Orders", token: "test" },
    ),
  ).resolves.toEqual({ error: "Stale Request ID test", conflict: true });
});
it("rejects malformed evidence before it reaches the conversation", async () => {
  vi.stubGlobal(
    "fetch",
    vi.fn().mockResolvedValue(
      Response.json({
        type: "TABLE",
        version: 1,
        latestVersion: 1,
        id: "one",
        question: "Orders",
      }),
    ),
  );
  await expect(
    requestConversation(conversationUrl("one"), new AbortController().signal),
  ).rejects.toThrow();
});
