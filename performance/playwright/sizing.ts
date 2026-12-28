import { execFileSync } from "node:child_process";
import assert from "node:assert/strict";
import { chromium } from "playwright";
import { root, api, login, sleep, stub } from "./common.ts";

const hosted = process.argv.includes("--hosted");
const expected = execFileSync(
  root + (hosted ? "performance/hosted" : "performance/sizing"),
  [
    "exec",
    "-T",
    "database",
    "psql",
    "-XAt",
    "-U",
    hosted ? "postgres" : "insightflow",
    "-d",
    "insightflow_analytics",
    "-c",
    `SELECT count(*) FROM orders
   WHERE created_at >= '2025-01-01 00:00+05:30'
   GROUP BY extract(year FROM created_at AT TIME ZONE 'Asia/Kolkata')
   ORDER BY extract(year FROM created_at AT TIME ZONE 'Asia/Kolkata')`,
  ],
  { encoding: "utf8" },
)
  .trim()
  .split("\n")
  .map(Number);
assert.equal(expected.length, 2);
const browser = await chromium.launch(
  process.env.CHROME ? { channel: "chrome" } : {},
);
try {
  const users = await Promise.all([
    login(browser, 1, hosted),
    login(browser, 2, hosted),
  ]);
  const question =
    "Investigate yearly order counts, compare 2026 against 2025 in Asia/Kolkata.";
  const before = await stub("slow");
  const start = Date.now();
  const jobs = await Promise.all(
    Array.from({ length: hosted ? 5 : 2 }, async (_, index) => {
      const { context } = users[index % users.length];
      const request = context.request;
      const me = await request.get("/api/v1/me");
      const headers = { "X-CSRF-TOKEN": (await me.json()).csrfToken };
      const response = await request.post(api, { headers, data: { question } });
      assert.equal(response.status(), 202);
      return { request, path: api + "/" + (await response.json()).id };
    }),
  );
  assert.equal((await jobs[0].request.get(jobs[1].path)).status(), 404);
  while ((await stub()).calls < before.calls + jobs.length) {
    assert.ok(Date.now() - start < 10000, "Workers did not start");
    await sleep(100);
  }
  const states = await Promise.all(
    jobs.map(async ({ request, path }) => {
      const response = await request.get(path);
      assert.equal(response.status(), 200);
      return (await response.json()).progress.state;
    }),
  );
  assert.deepEqual(states, Array(jobs.length).fill("RUNNING"));
  const loginStart = Date.now();
  const [, ...results] = await Promise.all([
    login(browser, 3, hosted).then(() =>
      console.log("Fresh login ms", Date.now() - loginStart),
    ),
    ...jobs.map(async ({ request, path }) => {
      while (Date.now() - start < 95000) {
        const response = await request.get(path);
        assert.equal(response.status(), 200);
        const item = await response.json();
        assert.notEqual(item.progress.state, "FAILED");
        if (item.progress.state === "COMPLETED") {
          assert.equal(item.type, "TABLE");
          assert.ok(item.investigation.findings.measured.length);
          assert.equal(item.rows.length, 2);
          const counts = item.rows.map((row: string[]) => Number(row[1]));
          assert.deepEqual(counts, expected);
          return { counts, ms: Date.now() - start };
        }
        await sleep(250);
      }
      throw new Error("Investigation timed out");
    }),
  ]);
  assert.equal((await stub()).calls - before.calls, 2 * jobs.length);
  console.log(results);
} finally {
  await browser.close();
  await stub("normal");
}
