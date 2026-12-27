import assert from "node:assert/strict";
import { chromium } from "playwright";
import { login, stack, api, sleep, stub, origin } from "./common.ts";

async function until<T>(check: () => Promise<T>, timeout = 30000) {
  const end = Date.now() + timeout;
  while (Date.now() < end) {
    const value = await check();
    if (value) return value;
    await sleep(200);
  }
  throw new Error("Recovery deadline exceeded");
}
const browser = await chromium.launch(
  process.env.CHROME ? { channel: "chrome" } : {},
);
try {
  const owner = await login(browser, 1);
  const other = await login(browser, 2);
  const client = owner.context.request;
  const question =
    "Count distinct orders with at least one item across all statuses.";
  async function post(path = api, data: object = { question }, expected = 202) {
    const res = await client.post(path, { headers: owner.headers, data });
    assert.equal(res.status(), expected);
    return await res.json();
  }
  async function state(id: string, expected: string) {
    return until(async () => {
      const res = await client.get(api + "/" + id);
      assert.equal(res.status(), 200);
      const item = await res.json();
      return item.progress.state === expected && item;
    });
  }
  async function healthy() {
    await stub("normal");
    const item = await state((await post()).id, "COMPLETED");
    assert.equal(item.type, "TABLE");
    assert.equal(item.rows[0][0], "25000");
    return item.id;
  }
  const saved = await healthy();
  assert.equal(
    (await other.context.request.get(api + "/" + saved)).status(),
    404,
  );
  const hidden = await other.context.request.get(
    api + "?q=" + encodeURIComponent(question),
  );
  assert.ok(
    !(await hidden.json()).items.some((item: any) => item.id === saved),
  );
  for (const [mode, limit] of [
    ["429", 1],
    ["503", 5],
    ["invalid", 1],
    ["timeout", 1],
  ] as const) {
    const before = await stub(mode);
    const begin = Date.now();
    const failed = await state((await post()).id, "FAILED");
    assert.equal(failed.type, "FAILED");
    const calls = (await stub()).calls - before.calls;
    assert.equal(calls, limit);
    const recover = Date.now();
    await healthy();
    console.log(mode, {
      calls,
      failureMs: recover - begin,
      recoveryMs: Date.now() - recover,
    });
  }
  const before = await stub("timeout");
  const ids = [];
  for (let n = 0; n < 6; n++) ids.push((await post()).id);
  await until(async () => (await stub()).calls === before.calls + 2);
  const rejected = await post(api, { question }, 503);
  assert.match(
    (await state(rejected.conversationId, "FAILED")).detail,
    /queue is full/i,
  );
  for (const id of [...ids.slice(2), ...ids.slice(0, 2)]) {
    await post(api + "/" + id + "/versions/1/cancel", {}, 200);
    await state(id, "CANCELLED");
  }
  assert.equal((await stub()).calls, before.calls + 2);
  await healthy();
  console.log("Overload and cancellation passed");
  const checkpoint = await stub("timeout");
  const interrupted = (await post()).id;
  await until(async () => (await stub()).calls > checkpoint.calls);
  const crash = Date.now();
  stack(["kill", "-s", "SIGKILL", "backend"]);
  stack(["start", "backend"]);
  await until(
    async () =>
      fetch(origin + "/api/health").then(
        (r) => r.ok,
        () => false,
      ),
    90000,
  );
  await state(interrupted, "INTERRUPTED");
  assert.equal((await stub("normal")).calls, checkpoint.calls + 1);
  const retry = await post(api + "/" + interrupted + "/versions", {
    expectedVersion: 1,
  });
  assert.equal(retry.version, 2);
  await state(interrupted, "COMPLETED");
  assert.equal(
    (await (await client.get(api + "/" + interrupted + "?version=1")).json())
      .progress.state,
    "INTERRUPTED",
  );
  console.log("Crash to successful explicit retry ms", Date.now() - crash);
  try {
    stack(["stop", "redis"]);
    assert.equal((await client.get(api + "/" + saved)).status(), 503);
  } finally {
    stack(["start", "redis"]);
  }
  const restored = Date.now();
  await until(async () => (await client.get("/api/v1/me")).status() === 401);
  const fresh = await login(browser, 1);
  assert.equal(
    (await fresh.context.request.get(api + "/" + saved)).status(),
    200,
  );
  console.log(
    "Redis start to reauthenticated history ms",
    Date.now() - restored,
  );
} finally {
  await stub("normal");
  await browser.close();
}
