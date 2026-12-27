import { chromium } from "playwright";
import { spawn } from "node:child_process";
import {
  appendFileSync,
  existsSync,
  mkdirSync,
  readFileSync,
  unlinkSync,
  writeFileSync,
} from "node:fs";
import { once } from "node:events";
import assert from "node:assert/strict";
import { root, db, login, sleep, stub } from "./common.ts";
import { workspace } from "./workspace.ts";

const mix = process.argv[2] || "4";
const mode = process.argv[3] || "normal";
const warmup = Number(process.env.WARMUP ?? 10),
  measure = Number(process.env.MEASURE ?? 45);
assert.ok(["slow", "normal"].includes(mode));
assert.ok(["lookup", "comparison", "browser", "large", "4", "8"].includes(mix));
const team = ["lookup", "lookup", "comparison", "browser"];
const roles = mix === "4" ? team : mix === "8" ? [...team, ...team] : [mix];
const dir = process.env.RUN_DIR;
assert.ok(dir);
mkdirSync(dir, { mode: 0o700 });
const browser = await chromium.launch(
  process.env.CHROME ? { channel: "chrome" } : {},
);
try {
  await stub(mode);
  const browsers = [];
  for (const [i, role] of roles.entries()) {
    const actor = await login(browser, i + 1);
    if (role === "browser" || role === "large") {
      db(readFileSync(root + "performance/seed.sql", "utf8"), "insightflow", [
        "-v",
        "email=" + actor.email,
      ]);
      browsers.push({ page: actor.page, user: i + 1 });
    } else {
      appendFileSync(dir + "/sessions", role + " " + actor.session + "\n", {
        mode: 0o600,
      });
      await actor.context.close();
    }
  }
  const analytics = "insightflow_analytics";
  const count = db(
    "select count(*) from orders o where exists (select 1 from order_items i where i.order_id=o.id);",
    analytics,
  );
  const years = db(
    "select count(id) from orders where created_at >= '2025-01-01 00:00+05:30' group by extract(year from created_at at time zone 'Asia/Kolkata') order by extract(year from created_at at time zone 'Asia/Kolkata');",
    analytics,
  ).split("\n");
  assert.equal(years.length, 2);
  let done = Promise.resolve(0 as number | null);
  let start = Date.now();
  if (existsSync(dir + "/sessions")) {
    const child = spawn(
      root + "backend/insightflow-app/mvnw",
      [
        "-B",
        "-ntp",
        "-f",
        "performance/gatling/pom.xml",
        "gatling:test",
        "-Dgatling.simulationClass=WorkspaceSimulation",
      ],
      {
        cwd: root,
        stdio: "inherit",
        env: {
          ...process.env,
          RUN_DIR: dir,
          STRESS: String(mix === "8"),
          WARMUP: String(warmup),
          MEASURE: String(measure),
          ORDER_COUNT: count,
          YEAR_ONE: years[0],
          YEAR_TWO: years[1],
        },
      },
    );
    done = once(child, "exit").then(([code]) => code);
    while (!existsSync(dir + "/ready")) {
      assert.equal(child.exitCode, null, "Gatling startup failed");
      await sleep(100);
    }
    start = Number(readFileSync(dir + "/ready", "utf8"));
    unlinkSync(dir + "/sessions");
  }
  writeFileSync(
    dir + "/run.json",
    JSON.stringify({ mix, mode, warmup, measure, start, roles, count, years }),
  );
  const results = await Promise.allSettled(
    browsers.map((b) =>
      workspace(b.page, b.user, dir, start, warmup, measure, mix === "large"),
    ),
  );
  const exit = await done;
  for (const result of results)
    if (result.status === "rejected") throw result.reason;
  assert.equal(exit, 0);
  writeFileSync(dir + "/complete", "ok");
} finally {
  if (existsSync(dir + "/sessions")) unlinkSync(dir + "/sessions");
  await browser.close();
}
