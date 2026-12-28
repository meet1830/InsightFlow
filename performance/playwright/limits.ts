import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { chromium } from "playwright";
import { api, login, root, stub } from "./common.ts";

// Disposable HTTPS lab only. Keep session keys intact.
function redis(...args: string[]) {
  return execFileSync(
    root + "performance/hosted",
    ["exec", "-T", "redis", "redis-cli", "--raw", ...args],
    { encoding: "utf8" },
  ).trim();
}
function reset() {
  const keys = redis("KEYS", "usage:*");
  if (keys) redis("DEL", ...keys.split("\n"));
}

const browser = await chromium.launch(
  process.env.CHROME ? { channel: "chrome" } : {},
);
try {
  reset();
  const { context } = await login(browser, 1, true);
  const client = context.request;
  const me = await (await client.get("/api/v1/me")).json();
  const headers = { "X-CSRF-TOKEN": me.csrfToken };
  const data = {
    question:
      "Count distinct orders with at least one item across all statuses.",
  };
  const first = await client.post(api, { headers, data });
  assert.equal(first.status(), 202);
  const saved = api + "/" + (await first.json()).id;
  assert.match(
    await (await client.get(saved + "/versions/1/events")).text(),
    /COMPLETED/,
  );
  const before = await stub();
  const keys = redis("KEYS", "usage:*").split("\n");
  assert.equal(keys.length, 3);
  for (const [suffix, count, message] of [
    ["model", 3000, "AI allowance"],
    ["questions", 250, "250 questions"],
    ["personal", 50, "50 questions"],
  ] as const) {
    const key = keys.find((k) =>
      suffix === "personal"
        ? !k.endsWith(":model") && !k.endsWith(":questions")
        : k.endsWith(":" + suffix),
    )!;
    assert.ok(key);
    redis("SET", key, String(count), "KEEPTTL");
    const denied = await client.post(saved + "/versions", {
      headers,
      data: { expectedVersion: 1 },
    });
    assert.equal(denied.status(), 429);
    assert.match((await denied.json()).detail, new RegExp(message));
    redis("SET", key, "1", "KEEPTTL");
    const original = await (await client.get(saved)).json();
    assert.equal(original.latestVersion, 1);
    assert.equal(original.rows[0][0], "25000");
  }
  assert.equal((await stub()).calls, before.calls);
  assert.equal((await client.get("/internal/registration")).status(), 404);
  for (let i = 1; i <= 6; i++) {
    const attempt = await client.post(
      "/realms/insightflow/login-actions/registration",
      {
        headers: {
          "X-Registration-IP": "192.0.2." + i,
          "X-Forwarded-For": "192.0.2." + i,
        },
        form: {},
        maxRedirects: 0,
      },
    );
    if (i <= 5) assert.ok(attempt.status() < 500 && attempt.status() !== 429);
    else assert.equal(attempt.status(), 429);
  }
  console.log(
    "Hosted quota denial, saved history and registration checks passed",
  );
} finally {
  await browser.close();
  reset();
}
